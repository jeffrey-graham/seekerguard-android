#!/usr/bin/env python3
"""Server-side CoinGecko Analyst + Solana Mainnet RPC collector for SeekerGuard Android.

Runs locally (reading ~/.config/coingecko/analyst_api_key or COINGECKO_API_KEY) and on
GitHub Actions cron (encrypted COINGECKO_API_KEY secret) to publish a fresh, zero-key-in-APK
JSON API feed to `docs/api/market_feed.json` (served via GitHub Pages HTTPS CDN).
"""

from __future__ import annotations

import base64
import datetime as dt
import hashlib
import json
import os
import struct
import time
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
OUT_API_DIR = ROOT / "docs" / "api"
OUT_FEED = OUT_API_DIR / "market_feed.json"

CG_BASE = "https://pro-api.coingecko.com/api/v3"
SOLANA_RPC = "https://api.mainnet-beta.solana.com"
SPL_TOKEN_PROGRAM = "TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA"
TOKEN_2022_PROGRAM = "TokenzQdBNbLqP5VEhdkAS6EPFLC1PHnBqCXEpPxuEb"

FEATURED_SOLANA_MINTS = {
    "seeker": ("SKR", "Seeker (Solana Mobile)", "SKRbvo6Gf7GondiT3BbTfuRDPqLWei4j2Qy2NPGZhW3"),
    "nvidia-xstock": ("NVDAx", "NVIDIA xStock", "Xsc9qvGR1efVDFGLrVsmkzv3qi45LTBjeUKSPmx9qEh"),
    "sp500-xstock": ("SPYx", "S&P 500 xStock", "XsoCS1TfEyfFhfvj8EtZ528L3CaKBDBRqRapnBbDF2W"),
    "nasdaq-xstock": ("QQQx", "Nasdaq-100 xStock", "Xs8S1uUs1zvS2p7iwtsG3b6fkhpvmwz4GYU3gWAmWHZ"),
    "tesla-xstock": ("TSLAx", "Tesla xStock", "XsDoVfqeBukxuZHWhdvWHBhgEHjGNst4MLodqsJHzoB"),
    "apple-xstock": ("AAPLx", "Apple xStock", "XsbEhLAtcf6HdfpFZ5xEMdqW8nfAvcsP5bdudRLJzJp"),
}

BASE58_ALPHABET = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz"


def b58encode(data: bytes) -> str:
    num = int.from_bytes(data, "big")
    chars = []
    while num > 0:
        num, rem = divmod(num, 58)
        chars.append(BASE58_ALPHABET[rem])
    for b in data:
        if b == 0:
            chars.append("1")
        else:
            break
    return "".join(reversed(chars)) or "1"


def load_cg_key() -> str:
    env_k = os.environ.get("COINGECKO_API_KEY", "").strip()
    if env_k:
        return env_k
    cfg = Path.home() / ".config" / "coingecko" / "analyst_api_key"
    if cfg.exists():
        return cfg.read_text(encoding="utf-8").strip()
    raise RuntimeError("Missing COINGECKO_API_KEY env var or ~/.config/coingecko/analyst_api_key")


def cg_get(path: str, params: dict | None, api_key: str) -> tuple[dict | list, str]:
    qs = f"?{urllib.parse.urlencode(params)}" if params else ""
    url = f"{CG_BASE}{path}{qs}"
    req = urllib.request.Request(
        url,
        headers={
            "Accept": "application/json",
            "x-cg-pro-api-key": api_key,
            "User-Agent": "SeekerGuard-Backend/1.0",
        },
    )
    for attempt in range(3):
        try:
            with urllib.request.urlopen(req, timeout=20) as r:
                raw = r.read()
                digest = hashlib.sha256(raw).hexdigest()
                return json.loads(raw.decode("utf-8")), digest
        except urllib.error.HTTPError as e:
            if e.code in (429, 500, 502, 503, 504) and attempt < 2:
                time.sleep(1.5 * (attempt + 1))
                continue
            raise
    raise RuntimeError(f"CoinGecko request failed for {path}")


def rpc_call(method: str, params: list) -> dict:
    body = json.dumps({"jsonrpc": "2.0", "id": 1, "method": method, "params": params}).encode("utf-8")
    req = urllib.request.Request(
        SOLANA_RPC,
        data=body,
        headers={"Content-Type": "application/json", "User-Agent": "SeekerGuard-Backend/1.0"},
    )
    with urllib.request.urlopen(req, timeout=15) as r:
        return json.loads(r.read().decode("utf-8"))


def parse_mint_b64(b64_data: str, owner: str) -> dict:
    raw = base64.b64decode(b64_data)
    if len(raw) < 82:
        return {"valid": False}
    mint_opt = struct.unpack_from("<I", raw, 0)[0]
    mint_auth = b58encode(raw[4:36]) if mint_opt == 1 else None
    supply = struct.unpack_from("<Q", raw, 36)[0]
    decimals = raw[44]
    freeze_opt = struct.unpack_from("<I", raw, 46)[0]
    freeze_auth = b58encode(raw[50:82]) if freeze_opt == 1 else None
    return {
        "valid": True,
        "token_program": "Token-2022" if owner == TOKEN_2022_PROGRAM else "SPL-Token",
        "decimals": int(decimals),
        "ui_supply": float(supply) / (10 ** int(decimals)) if decimals <= 18 else 0.0,
        "mint_authority_active": mint_opt == 1,
        "mint_authority": mint_auth,
        "freeze_authority_active": freeze_opt == 1,
        "freeze_authority": freeze_auth,
    }


def inspect_mints_rpc(mints: list[str]) -> tuple[dict[str, dict], int]:
    out: dict[str, dict] = {}
    slot = 0
    unique = [m for m in dict.fromkeys(mints) if m and len(m) >= 32]
    for i in range(0, len(unique), 80):
        batch = unique[i : i + 80]
        res = rpc_call("getMultipleAccounts", [batch, {"encoding": "base64", "commitment": "confirmed"}])
        slot = max(slot, int(res.get("result", {}).get("context", {}).get("slot", 0)))
        vals = res.get("result", {}).get("value", [])
        for mint, acc in zip(batch, vals):
            if not acc or not acc.get("data"):
                continue
            data_field = acc["data"]
            b64 = data_field[0] if isinstance(data_field, list) else data_field
            owner = acc.get("owner", SPL_TOKEN_PROGRAM)
            out[mint] = parse_mint_b64(b64, owner)
    return out, slot


def classify_pool(p: dict, rpc_info: dict) -> dict:
    reserve = float(p.get("reserve_usd") or 0.0)
    vol24 = float(p.get("volume_24h_usd") or 0.0)
    chg24 = float(p.get("change_24h_pct") or 0.0)
    has_cg = bool(p.get("coingecko_id"))
    sym = str(p.get("symbol") or "")
    name = str(p.get("pair_name") or "")

    has_confusable = any(
        (0x0370 <= ord(ch) <= 0x058F) or (0x13A0 <= ord(ch) <= 0x13FF) for ch in (sym + name)
    )
    is_homoglyph = has_confusable and not has_cg
    is_phantom_tvl = (
        (reserve >= 50_000_000 and vol24 < 50_000)
        or (reserve >= 5_000_000 and (vol24 / max(1.0, reserve)) < 0.0005 and not has_cg)
        or (reserve >= 100_000_000 and not has_cg)
    )
    is_extreme = abs(chg24) >= 5000 and not has_cg

    flags = []
    score = 12
    if is_homoglyph:
        flags.append("UNICODE_HOMOGLYPH_SPOOF")
        score += 75
    if is_phantom_tvl:
        flags.append("PHANTOM_SPAM_TVL")
        score += 65
    if is_extreme:
        flags.append("EXTREME_PRICE_ANOMALY")
        score += 45
    if rpc_info.get("freeze_authority_active") and not has_cg:
        flags.append("UNLISTED_FREEZE_AUTHORITY")
        score += 55
    if rpc_info.get("mint_authority_active") and not has_cg:
        flags.append("ACTIVE_MINT_AUTHORITY")
        score += 30
    if reserve < 25_000:
        flags.append("THIN_LIQUIDITY")
        score += 25
    if not has_cg:
        score += 15
    if vol24 < 10_000:
        score += 12

    score = max(3, min(99, score))
    if is_homoglyph or is_phantom_tvl or is_extreme or (rpc_info.get("freeze_authority_active") and not has_cg):
        verdict = "DANGER"
    elif score >= 45 or (rpc_info.get("mint_authority_active") and not has_cg):
        verdict = "CAUTION"
    else:
        verdict = "SAFE"

    max_safe_2pct = 0 if verdict == "DANGER" else int(round((0.5 * reserve * 0.02) / 0.98))
    return {
        "verdict": verdict,
        "risk_score": score,
        "flags": flags,
        "max_safe_swap_usd": max_safe_2pct,
    }


def main() -> None:
    api_key = load_cg_key()
    t0 = time.time()
    digests: dict[str, str] = {}

    # 1. Solana ecosystem coins + RWA / tokenized stocks via CoinGecko Analyst
    eco_data, digests["solana_ecosystem"] = cg_get(
        "/coins/markets",
        {
            "vs_currency": "usd",
            "category": "solana-ecosystem",
            "order": "market_cap_desc",
            "per_page": 50,
            "page": 1,
            "price_change_percentage": "1h,24h,7d",
        },
        api_key,
    )
    rwa_data, digests["featured_skr_and_xstocks"] = cg_get(
        "/coins/markets",
        {
            "vs_currency": "usd",
            "ids": ",".join(FEATURED_SOLANA_MINTS.keys()),
            "order": "market_cap_desc",
            "per_page": 20,
            "page": 1,
            "price_change_percentage": "24h,7d",
        },
        api_key,
    )
    featured_pools_raw = []
    for cid, (_, _, mint) in FEATURED_SOLANA_MINTS.items():
        try:
            pr, pdig = cg_get(f"/onchain/networks/solana/tokens/{mint}/pools", {"include": "base_token,dex", "page": 1}, api_key)
            digests[f"featured_{cid}"] = pdig
            top_item = (pr.get("data") or [])[:1]
            if top_item:
                featured_pools_raw.append((cid, {"data": top_item, "included": pr.get("included", [])}))
        except Exception:
            pass

    # 2. On-chain Solana pools: trending + megafilter volume + megafilter reserve (catches real spam traps too!)
    trending_raw, digests["onchain_trending"] = cg_get(
        "/onchain/networks/solana/trending_pools", {"include": "base_token,dex", "page": 1}, api_key
    )
    top_vol_raw, digests["onchain_megafilter_vol"] = cg_get(
        "/onchain/pools/megafilter",
        {"networks": "solana", "sort": "h24_volume_usd_desc", "include": "base_token,dex", "page": 1},
        api_key,
    )
    top_res_raw, digests["onchain_megafilter_res"] = cg_get(
        "/onchain/pools/megafilter",
        {"networks": "solana", "sort": "reserve_in_usd_desc", "include": "base_token,dex", "page": 1},
        api_key,
    )

    # Build lookup of CoinGecko coin prices by id
    cg_ref: dict[str, dict] = {}
    for row in (eco_data or []) + (rwa_data or []):
        cid = row.get("id")
        if cid:
            cg_ref[cid] = {
                "id": cid,
                "symbol": str(row.get("symbol") or "").upper(),
                "name": row.get("name") or "",
                "price_usd": float(row.get("current_price") or 0.0),
                "market_cap_usd": float(row.get("market_cap") or 0.0),
                "volume_24h_usd": float(row.get("total_volume") or 0.0),
                "change_24h_pct": float(row.get("price_change_percentage_24h") or 0.0),
            }

    pools_by_addr: dict[str, dict] = {}
    sources = [
        ("trending", trending_raw),
        ("top_volume", top_vol_raw),
        ("top_reserve", top_res_raw),
    ] + [(f"featured_{cid}", pay) for cid, pay in featured_pools_raw]
    for cohort, payload in sources:
        included = {}
        for inc in payload.get("included", []):
            included[(inc.get("type"), inc.get("id"))] = inc.get("attributes", {})
        for item in payload.get("data", []):
            attrs = item.get("attributes", {})
            addr = attrs.get("address")
            if not addr:
                continue
            base_id = (item.get("relationships", {}).get("base_token", {}).get("data") or {}).get("id")
            dex_id = (item.get("relationships", {}).get("dex", {}).get("data") or {}).get("id")
            base_attr = included.get(("token", base_id), {})
            dex_attr = included.get(("dex", dex_id), {})
            mint = base_attr.get("address") or (base_id.split("_", 1)[1] if base_id and "_" in base_id else "")
            if addr not in pools_by_addr:
                pools_by_addr[addr] = {
                    "pool_address": addr,
                    "pair_name": attrs.get("name") or "",
                    "symbol": base_attr.get("symbol") or (attrs.get("name") or "").split("/")[0].strip(),
                    "token_name": base_attr.get("name") or base_attr.get("symbol") or "",
                    "mint": mint,
                    "dex": dex_attr.get("name") or dex_id or "Solana DEX",
                    "coingecko_id": base_attr.get("coingecko_coin_id"),
                    "price_usd": float(attrs.get("base_token_price_usd") or 0.0),
                    "reserve_usd": float(attrs.get("reserve_in_usd") or 0.0),
                    "fdv_usd": float(attrs.get("fdv_usd") or 0.0),
                    "volume_24h_usd": float((attrs.get("volume_usd") or {}).get("h24") or 0.0),
                    "change_1h_pct": float((attrs.get("price_change_percentage") or {}).get("h1") or 0.0),
                    "change_24h_pct": float((attrs.get("price_change_percentage") or {}).get("h24") or 0.0),
                    "buys_24h": int(((attrs.get("transactions") or {}).get("h24") or {}).get("buys") or 0),
                    "sells_24h": int(((attrs.get("transactions") or {}).get("h24") or {}).get("sells") or 0),
                    "pool_created_at": attrs.get("pool_created_at") or "",
                    "cohorts": [cohort],
                }
            else:
                if cohort not in pools_by_addr[addr]["cohorts"]:
                    pools_by_addr[addr]["cohorts"].append(cohort)

    all_pools = list(pools_by_addr.values())
    mints = [p["mint"] for p in all_pools if p.get("mint")]
    rpc_map, slot = inspect_mints_rpc(mints)

    enriched_pools = []
    for p in all_pools:
        rinfo = rpc_map.get(p["mint"], {})
        assessment = classify_pool(p, rinfo)
        ref = cg_ref.get(p.get("coingecko_id") or "")
        p["solana_rpc"] = {
            "token_program": rinfo.get("token_program", "SPL-Token"),
            "mint_authority_active": bool(rinfo.get("mint_authority_active", False)),
            "freeze_authority_active": bool(rinfo.get("freeze_authority_active", False)),
        }
        p["cex_ref_price_usd"] = ref["price_usd"] if ref else None
        p["security"] = assessment
        enriched_pools.append(p)

    # Sort nicely: SAFE by 24h volume first, then CAUTION, then DANGER (keep up to 65 pools)
    rank = {"SAFE": 0, "CAUTION": 1, "DANGER": 2}
    enriched_pools.sort(key=lambda x: (rank.get(x["security"]["verdict"], 3), -x["volume_24h_usd"]))

    # Extract Tokenized Stocks / RWA tokens on Solana + SKR Seeker token
    rwa_cards = []
    for cid, (sym, title, mint) in FEATURED_SOLANA_MINTS.items():
        if cid == "seeker":
            continue
        matched = next((p for p in enriched_pools if p.get("mint") == mint), None)
        ref = cg_ref.get(cid)
        if matched:
            rwa_cards.append(matched)
        elif ref:
            rinfo = rpc_map.get(mint, {})
            rwa_cards.append(
                {
                    "pool_address": mint,
                    "pair_name": f"{sym} / USD",
                    "symbol": sym,
                    "token_name": title,
                    "mint": mint,
                    "dex": "Solana RWA",
                    "coingecko_id": cid,
                    "price_usd": ref["price_usd"],
                    "reserve_usd": 0.0,
                    "fdv_usd": ref["market_cap_usd"],
                    "volume_24h_usd": ref["volume_24h_usd"],
                    "change_1h_pct": 0.0,
                    "change_24h_pct": ref["change_24h_pct"],
                    "buys_24h": 0,
                    "sells_24h": 0,
                    "pool_created_at": "",
                    "cohorts": ["featured_rwa"],
                    "solana_rpc": {
                        "token_program": rinfo.get("token_program", "Token-2022"),
                        "mint_authority_active": bool(rinfo.get("mint_authority_active", False)),
                        "freeze_authority_active": bool(rinfo.get("freeze_authority_active", False)),
                    },
                    "cex_ref_price_usd": ref["price_usd"],
                    "security": {"verdict": "SAFE", "risk_score": 14, "flags": [], "max_safe_swap_usd": 25000},
                }
            )

    sol_ref = cg_ref.get("solana") or {"price_usd": 0.0, "change_24h_pct": 0.0}
    skr_ref = cg_ref.get("seeker")
    if skr_ref:
        skr_ref = {**skr_ref, "mint": FEATURED_SOLANA_MINTS["seeker"][2]}

    OUT_API_DIR.mkdir(parents=True, exist_ok=True)
    feed = {
        "schema_version": "1.0.0",
        "attribution": "Data by CoinGecko",
        "generated_at_utc": dt.datetime.now(dt.timezone.utc).isoformat(),
        "solana_rpc_slot": slot,
        "sol_price_usd": sol_ref["price_usd"],
        "sol_change_24h_pct": sol_ref["change_24h_pct"],
        "skr_reference": skr_ref,
        "summary": {
            "pools_indexed": len(enriched_pools),
            "safe_count": sum(1 for x in enriched_pools if x["security"]["verdict"] == "SAFE"),
            "caution_count": sum(1 for x in enriched_pools if x["security"]["verdict"] == "CAUTION"),
            "danger_blocked_count": sum(1 for x in enriched_pools if x["security"]["verdict"] == "DANGER"),
            "mints_rpc_verified": len(rpc_map),
            "rwa_solana_tokens": len(rwa_cards),
        },
        "provenance_sha256": digests,
        "rwa_stocks": rwa_cards[:12],
        "pools": enriched_pools[:60],
        "top_ecosystem": [cg_ref[r["id"]] for r in (eco_data or [])[:15] if r.get("id") in cg_ref],
    }

    OUT_FEED.write_text(json.dumps(feed, separators=(",", ":")), encoding="utf-8")
    kb = OUT_FEED.stat().st_size / 1024
    print(
        f"Generated {OUT_FEED} ({kb:.1f} KB) in {time.time() - t0:.1f}s | "
        f"slot={slot} | pools={len(enriched_pools)} (SAFE={feed['summary']['safe_count']}, "
        f"CAUTION={feed['summary']['caution_count']}, DANGER={feed['summary']['danger_blocked_count']}) | "
        f"RWA={len(rwa_cards)} | SOL=${sol_ref['price_usd']}"
    )


if __name__ == "__main__":
    main()
