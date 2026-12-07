/**
 * Optional Cloudflare Worker live proxy for arbitrary on-demand CoinGecko Analyst queries.
 * Deploy with: `wrangler secret put COINGECKO_API_KEY && wrangler deploy`
 * Keeps the CoinGecko API key 100% server-side and NEVER inside the Android APK.
 */
export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    const cors = {
      "Access-Control-Allow-Origin": "*",
      "Content-Type": "application/json; charset=utf-8",
      "Cache-Control": "public, max-age=60",
    };
    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: cors });
    }
    const mint = url.searchParams.get("mint");
    if (!mint || !/^[1-9A-HJ-NP-Za-km-z]{32,44}$/.test(mint)) {
      return new Response(JSON.stringify({ error: "Valid Base58 Solana mint required" }), { status: 400, headers: cors });
    }
    const upstream = await fetch(
      `https://pro-api.coingecko.com/api/v3/onchain/networks/solana/tokens/${mint}?include=top_pools`,
      {
        headers: {
          Accept: "application/json",
          "x-cg-pro-api-key": env.COINGECKO_API_KEY,
        },
      }
    );
    const body = await upstream.text();
    return new Response(body, { status: upstream.status, headers: cors });
  },
};
