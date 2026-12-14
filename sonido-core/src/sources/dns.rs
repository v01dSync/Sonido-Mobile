use std::collections::HashMap;
use std::net::{IpAddr, SocketAddr};
use std::sync::{Arc, Mutex};
use std::time::{Duration, Instant};

use reqwest::dns::{Addrs, Name, Resolve, Resolving};
use serde_json::Value;

const CACHE_TTL: Duration = Duration::from_secs(600);

/// DNS resolver that uses the OS resolver first and falls back to literal-IP DoH
/// (`1.1.1.1` / `8.8.8.8`) when system/emulator DNS resolution fails.
pub struct ResilientDnsResolver {
    doh_client: reqwest::Client,
    cache: Arc<Mutex<HashMap<String, (Vec<SocketAddr>, Instant)>>>,
}

impl ResilientDnsResolver {
    pub fn new() -> Self {
        let doh_client = reqwest::Client::builder()
            .connect_timeout(Duration::from_secs(6))
            .timeout(Duration::from_secs(8))
            .build()
            .unwrap_or_else(|_| reqwest::Client::new());

        Self {
            doh_client,
            cache: Arc::new(Mutex::new(HashMap::new())),
        }
    }
}

impl Default for ResilientDnsResolver {
    fn default() -> Self {
        Self::new()
    }
}

impl Resolve for ResilientDnsResolver {
    fn resolve(&self, name: Name) -> Resolving {
        let host = name.as_str().to_string();
        let doh_client = self.doh_client.clone();
        let cache = Arc::clone(&self.cache);

        Box::pin(async move {
            if let Ok(ip) = host.parse::<IpAddr>() {
                let addrs: Addrs = Box::new(std::iter::once(SocketAddr::new(ip, 0)));
                return Ok(addrs);
            }

            // Fast path: OS system DNS
            if let Ok(iter) = tokio::net::lookup_host((host.as_str(), 0)).await {
                let addrs: Vec<SocketAddr> = iter.collect();
                if !addrs.is_empty() {
                    if let Ok(mut guard) = cache.lock() {
                        guard.insert(host.clone(), (addrs.clone(), Instant::now()));
                    }
                    let boxed: Addrs = Box::new(addrs.into_iter());
                    return Ok(boxed);
                }
            }

            // Check fresh cache before hitting DoH
            if let Ok(guard) = cache.lock() {
                if let Some((cached, ts)) = guard.get(&host) {
                    if ts.elapsed() < CACHE_TTL && !cached.is_empty() {
                        let boxed: Addrs = Box::new(cached.clone().into_iter());
                        return Ok(boxed);
                    }
                }
            }

            // Fallback: literal-IP DNS-over-HTTPS (Cloudflare & Google)
            let doh_addrs = resolve_via_doh(&doh_client, &host).await?;
            if let Ok(mut guard) = cache.lock() {
                guard.insert(host, (doh_addrs.clone(), Instant::now()));
            }
            let boxed: Addrs = Box::new(doh_addrs.into_iter());
            Ok(boxed)
        })
    }
}

async fn resolve_via_doh(
    client: &reqwest::Client,
    host: &str,
) -> Result<Vec<SocketAddr>, Box<dyn std::error::Error + Send + Sync>> {
    let endpoints = [
        "https://1.1.1.1/dns-query",
        "https://8.8.8.8/resolve",
    ];
    let mut last_err = String::new();

    for endpoint in endpoints {
        let resp = match client
            .get(endpoint)
            .header("Accept", "application/dns-json")
            .query(&[("name", host), ("type", "A")])
            .send()
            .await
        {
            Ok(r) => r,
            Err(e) => {
                last_err = format!("{endpoint}: {e}");
                continue;
            }
        };

        if !resp.status().is_success() {
            last_err = format!("{endpoint}: HTTP {}", resp.status());
            continue;
        }

        let json: Value = match resp.json().await {
            Ok(v) => v,
            Err(e) => {
                last_err = format!("{endpoint}: JSON {e}");
                continue;
            }
        };

        let mut addrs = Vec::new();
        if let Some(answers) = json.get("Answer").and_then(|v| v.as_array()) {
            for ans in answers {
                let rr_type = ans.get("type").and_then(|v| v.as_u64()).unwrap_or(0);
                if rr_type == 1 || rr_type == 28 {
                    if let Some(ip_str) = ans.get("data").and_then(|v| v.as_str()) {
                        if let Ok(ip) = ip_str.trim().parse::<IpAddr>() {
                            addrs.push(SocketAddr::new(ip, 0));
                        }
                    }
                }
            }
        }

        if !addrs.is_empty() {
            return Ok(addrs);
        }
        last_err = format!("{endpoint}: empty DNS answers for {host}");
    }

    Err(format!("DNS resolution failed for {host}: {last_err}").into())
}
