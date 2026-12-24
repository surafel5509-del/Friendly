// Server-only, short-lived TURN credentials for a coturn server configured with use-auth-secret.
// The Android app receives no TURN shared secret and never receives a Supabase service-role key.
const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
};

function json(body: unknown, status = 200) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { ...corsHeaders, "Content-Type": "application/json" },
  });
}

async function hmacSha1Base64(secret: string, value: string): Promise<string> {
  const encoder = new TextEncoder();
  const key = await crypto.subtle.importKey(
    "raw",
    encoder.encode(secret),
    { name: "HMAC", hash: "SHA-1" },
    false,
    ["sign"],
  );
  const signature = await crypto.subtle.sign("HMAC", key, encoder.encode(value));
  let binary = "";
  new Uint8Array(signature).forEach((byte) => { binary += String.fromCharCode(byte); });
  return btoa(binary);
}

Deno.serve(async (request) => {
  if (request.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });
  if (request.method !== "POST") return json({ error: "Method not allowed" }, 405);

  const authorization = request.headers.get("Authorization");
  const supabaseUrl = Deno.env.get("SUPABASE_URL");
  const publishableKey = Deno.env.get("SUPABASE_PUBLISHABLE_KEY") ?? Deno.env.get("SUPABASE_ANON_KEY");
  const turnSecret = Deno.env.get("TURN_AUTH_SECRET");
  const turnUrls = Deno.env.get("TURN_URLS")?.split(",").map((value) => value.trim()).filter(Boolean);
  if (!authorization || !supabaseUrl || !publishableKey || !turnSecret || !turnUrls?.length) {
    return json({ error: "TURN credentials are not configured" }, 503);
  }

  try {
    // Verify the end-user JWT with Auth and use that same JWT for the RLS-protected
    // pairing query. No service-role credential is needed or accepted here.
    const userResponse = await fetch(`${supabaseUrl}/auth/v1/user`, {
      headers: { apikey: publishableKey, Authorization: authorization },
    });
    if (!userResponse.ok) return json({ error: "Authentication required" }, 401);
    const user = await userResponse.json();

    const query = new URLSearchParams({
      select: "id",
      status: "eq.APPROVED",
      or: `(provider_id.eq.${user.id},receiver_id.eq.${user.id})`,
      limit: "1",
    });
    const pairingResponse = await fetch(`${supabaseUrl}/rest/v1/pairing_sessions?${query}`, {
      headers: { apikey: publishableKey, Authorization: authorization },
    });
    if (!pairingResponse.ok) return json({ error: "Could not authorize pairing" }, 403);
    const sessions = await pairingResponse.json();
    if (!Array.isArray(sessions) || sessions.length === 0) {
      return json({ error: "An approved pairing is required" }, 403);
    }

    const expiresAt = Math.floor(Date.now() / 1000) + 600;
    const username = `${expiresAt}:${crypto.randomUUID()}`;
    const password = await hmacSha1Base64(turnSecret, username);
    return json({
      urls: turnUrls,
      username,
      password,
      expires_at: expiresAt * 1000,
      // The client must still perform the TURN 401 challenge to obtain realm/nonce.
    });
  } catch (_) {
    return json({ error: "Could not issue TURN credentials" }, 500);
  }
});
