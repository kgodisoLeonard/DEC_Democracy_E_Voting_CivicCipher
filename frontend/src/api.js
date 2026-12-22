export class ApiError extends Error {
  constructor(status, code, message) {
    super(message);
    this.name = "ApiError";
    this.status = status;
    this.code = code;
  }
}

export async function api(path, options = {}) {
  const method = options.method ?? "GET";
  const body = options.body;
  let response;
  try {
    response = await fetch(path, {
      method, credentials: "same-origin", cache: "no-store",
      headers: method === "POST" ? {"Content-Type": "application/json", "X-CivicCipher-Request": "1"} : {},
      body: method === "POST" ? JSON.stringify(body ?? {}) : undefined,
      // A local API can make several round trips to a remote database.
      signal: AbortSignal.timeout(["localhost","127.0.0.1"].includes(globalThis.location?.hostname) ? 45000 : 12000),
    });
  } catch {
    throw new ApiError(0, "NETWORK", "Unable to reach the service. Check the connection and try again.");
  }
  const type = response.headers.get("content-type") ?? "";
  if (!type.includes("application/json")) throw new ApiError(response.status, "INVALID_RESPONSE", "The service returned an unexpected response.");
  let payload;
  try { payload = await response.json(); } catch { throw new ApiError(response.status, "INVALID_RESPONSE", "The service returned an invalid response."); }
  if (!response.ok) throw new ApiError(response.status,payload.code ?? "ERROR",payload.message ?? "Request failed.");
  return payload;
}
