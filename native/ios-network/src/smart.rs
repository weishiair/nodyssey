//! A winner is an authenticated ECH connection, not just the first DNS reply or open TCP port.
use super::{
    fail, handshake, tls_config, BoxError, Connector, Lookup, Resolver, ResolverClient, Stream,
};
use rustls::{client::EchStatus, pki_types::ServerName};
use serde::{Deserialize, Serialize};
use std::{
    fs,
    net::{IpAddr, SocketAddr},
    path::PathBuf,
    sync::Arc,
    time::{Duration, Instant, SystemTime},
};
use tokio::{sync::Mutex, task::JoinSet, time::timeout};
use tokio_rustls::TlsConnector;

pub(super) const HOST: &str = "www.nodeseek.com";
const MAX_AGE: Duration = Duration::from_secs(30 * 60);
const MAX_CANDIDATES: usize = 3;

#[derive(Clone, Deserialize, Serialize, PartialEq, Eq)]
pub(super) struct Config {
    pub alternate: Resolver,
    network: Network,
}

#[derive(Clone, Deserialize, Serialize, PartialEq, Eq)]
struct Network {
    transport: String,
    generation: u64,
    directory: PathBuf,
}

#[derive(Clone, Deserialize, Serialize, PartialEq, Eq)]
struct Scope {
    transport: String,
    primary: String,
    ipv6: bool,
}

#[derive(Deserialize, Serialize)]
struct Winner {
    scope: Scope,
    ip: IpAddr,
    ech: Vec<u8>,
    selected: SystemTime,
    resolver: Option<usize>,
}

impl Winner {
    fn restore(path: &std::path::Path, scope: &Scope, generation: u64) -> Option<Self> {
        // Only the initial path can restore a previous launch. A path update always races again.
        if generation != 0 {
            return None;
        }
        let entry = serde_json::from_slice::<Self>(&fs::read(path).ok()?).ok()?;
        (entry.scope == *scope && entry.fresh()).then_some(entry)
    }

    fn fresh(&self) -> bool {
        self.selected.elapsed().is_ok_and(|age| age < MAX_AGE)
    }

    async fn open(&self) -> Result<Stream, BoxError> {
        let connector = TlsConnector::from(tls_config(Some(self.ech.clone()))?);
        let stream = handshake(
            SocketAddr::new(self.ip, 443),
            connector,
            ServerName::try_from(HOST)?,
        )
        .await?;
        match stream.tls.get_ref().1.ech_status() {
            EchStatus::Accepted => Ok(stream),
            EchStatus::Rejected => Err(fail("TLS", "ech_rejected")),
            _ => Err(fail("TLS", "handshake_failed")),
        }
    }
}

pub(super) struct Routes {
    alternate: ResolverClient,
    scope: Scope,
    path: PathBuf,
    winner: Mutex<Option<Arc<Winner>>>,
}

impl Routes {
    pub fn new(config: &Config, alternate: ResolverClient, primary: &str, ipv6: bool) -> Self {
        let network = &config.network;
        let scope = Scope {
            transport: network.transport.clone(),
            primary: primary.to_owned(),
            ipv6,
        };
        let path = network.directory.join("nodyssey-smart-route.json");
        let winner = Winner::restore(&path, &scope, network.generation).map(Arc::new);
        Self {
            alternate,
            scope,
            path,
            winner: Mutex::new(winner),
        }
    }

    pub async fn connect(&self, client: &Connector) -> Result<Stream, BoxError> {
        // Serialize cold discovery only. Concurrent connections can use the winner independently.
        let mut current = self.winner.lock().await;
        while let Some(cached) = current.clone().filter(|entry| entry.fresh()) {
            drop(current);
            if let Ok(Ok(stream)) = timeout(Duration::from_secs(2), cached.open()).await {
                client.observed(Lookup {
                    resolver: cached.resolver,
                    smart: true,
                    cached: true,
                    config: true,
                    millis: None,
                });
                return Ok(stream);
            }
            current = self.winner.lock().await;
            if current
                .as_ref()
                .is_some_and(|entry| Arc::ptr_eq(entry, &cached))
            {
                *current = None;
                let _ = fs::remove_file(&self.path);
            }
        }
        let (stream, winner) = timeout(Duration::from_secs(4), self.race(client))
            .await
            .map_err(|_| fail("TIMEOUT", "request_timeout"))??;
        let temp = self.path.with_extension("tmp");
        if let Ok(bytes) = serde_json::to_vec(&winner) {
            let _ = fs::write(&temp, bytes).and_then(|_| fs::rename(&temp, &self.path));
        }
        *current = Some(Arc::new(winner));
        Ok(stream)
    }

    async fn race(&self, client: &Connector) -> Result<(Stream, Winner), BoxError> {
        let mut sources = JoinSet::new();
        let started = Instant::now();
        for (index, resolver) in [&client.resolvers[0], &self.alternate]
            .into_iter()
            .enumerate()
        {
            let client = client.clone();
            let resolver = resolver.clone();
            sources.spawn(async move {
                client
                    .records(&resolver, HOST, 443)
                    .await
                    .map(|r| (index, r))
            });
        }
        let mut seen = Vec::new();
        let mut attempts = JoinSet::new();
        let mut last = fail("DNS", "no_address");
        let mut answered = false;
        // Dropping either JoinSet cancels its remaining work. Only the winning stream reaches HTTP.
        while !sources.is_empty() || !attempts.is_empty() {
            tokio::select! {
                Some(result) = sources.join_next(), if !sources.is_empty() => {
                    let (index, records) = match result.map_err(|_| fail("DNS", "resolver_connection"))? {
                        Ok(records) => records,
                        Err(error) => {
                            if !answered { last = error; }
                            continue;
                        }
                    };
                    answered = true;
                    let lookup = Lookup {
                        resolver: Some(index),
                        smart: true,
                        cached: false,
                        config: records.ech.is_some(),
                        millis: Some(started.elapsed().as_millis() as u64),
                    };
                    if seen.is_empty() {
                        client.observed(lookup);
                    }
                    let Some(ech) = records.ech else {
                        if seen.is_empty() { last = fail("ECH_CONFIG", "unsupported_or_invalid"); }
                        continue;
                    };
                    for ip in candidates(records.addrs, &ech, &mut seen, !sources.is_empty()) {
                        let winner = Winner {
                            scope: self.scope.clone(),
                            ip,
                            ech: ech.clone(),
                            selected: SystemTime::now(),
                            resolver: Some(index),
                        };
                        attempts.spawn(async move {
                            (winner.open().await, winner, lookup)
                        });
                    }
                }
                Some(result) = attempts.join_next(), if !attempts.is_empty() => {
                    let (stream, winner, lookup) = result.map_err(|_| fail("TCP", "connection_task"))?;
                    client.observed(lookup);
                    match stream {
                        Ok(stream) => return Ok((stream, winner)),
                        Err(error) => last = error,
                    }
                }
            }
        }
        Err(last)
    }
}

// Leave a slot for the slower provider and give IPv6 a chance even when there are many A records.
fn candidates(
    mut addrs: Vec<SocketAddr>,
    ech: &[u8],
    seen: &mut Vec<(IpAddr, Vec<u8>)>,
    pending: bool,
) -> Vec<IpAddr> {
    if let Some(i) = addrs
        .iter()
        .position(SocketAddr::is_ipv6)
        .filter(|&i| i > 1)
    {
        addrs.swap(1, i);
    }
    let start = seen.len();
    for addr in addrs {
        if seen.len() >= MAX_CANDIDATES - usize::from(pending) {
            break;
        }
        if !seen
            .iter()
            .any(|(ip, config)| *ip == addr.ip() && config == ech)
        {
            seen.push((addr.ip(), ech.to_vec()));
        }
    }
    seen[start..].iter().map(|(ip, _)| *ip).collect()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn stale_or_changed_paths_do_not_reuse_a_launch_winner() {
        let dir = std::env::temp_dir();
        let path = dir.join(format!("nodyssey-route-{}.json", std::process::id()));
        let mut winner = Winner {
            scope: Scope {
                transport: "WIFI".into(),
                primary: "west".into(),
                ipv6: false,
            },
            ip: "192.0.2.1".parse().unwrap(),
            ech: vec![1, 2, 3],
            selected: SystemTime::now(),
            resolver: Some(1),
        };
        fs::write(&path, serde_json::to_vec(&winner).unwrap()).unwrap();
        let restored = Winner::restore(&path, &winner.scope, 0).unwrap();
        assert_eq!(restored.resolver, Some(1));
        assert_eq!((restored.ip, restored.ech), (winner.ip, winner.ech.clone()));
        assert!(Winner::restore(&path, &winner.scope, 1).is_none());
        let cellular = Scope {
            transport: "CELLULAR".into(),
            ..winner.scope.clone()
        };
        assert!(Winner::restore(&path, &cellular, 0).is_none());
        winner.selected -= MAX_AGE;
        fs::write(&path, serde_json::to_vec(&winner).unwrap()).unwrap();
        assert!(Winner::restore(&path, &winner.scope, 0).is_none());
        fs::remove_file(path).unwrap();
    }

    #[test]
    fn a_fast_resolver_cannot_starve_ipv6_or_a_second_ech_config_for_the_same_ip() {
        let a: SocketAddr = "192.0.2.1:443".parse().unwrap();
        let b: SocketAddr = "192.0.2.2:443".parse().unwrap();
        let v6: SocketAddr = "[2001:db8::1]:443".parse().unwrap();
        let mut seen = Vec::new();
        assert_eq!(
            candidates(vec![a, b, v6], &[1], &mut seen, true),
            [a.ip(), v6.ip()]
        );
        assert!(candidates(vec![a], &[1], &mut seen, false).is_empty());
        assert_eq!(candidates(vec![a, b], &[2], &mut seen, false), [a.ip()]);
    }

    #[tokio::test]
    async fn an_invalid_cached_ech_config_cannot_open_a_plain_handshake() {
        let cached = Winner {
            scope: Scope {
                transport: "WIFI".into(),
                primary: "west".into(),
                ipv6: false,
            },
            ip: "192.0.2.1".parse().unwrap(),
            ech: vec![],
            selected: SystemTime::now(),
            resolver: Some(1),
        };
        assert_eq!(
            cached.open().await.err().unwrap().to_string(),
            "ECH_CONFIG:unsupported_or_invalid"
        );
    }
}
