import http from "node:http";

const port = Number(process.env.PORT ?? 8080);
const apiKey = process.env.OPENAI_API_KEY;
const model = process.env.OPENAI_MODEL ?? "gpt-4o-mini";
const requestWindowMs = 15 * 60 * 1000;
const requestLimit = 30;
const requestsByAddress = new Map();
const maxBodyBytes = 80 * 1024;
const maxHistoryMessages = 8;
const systemPrompt =
  "You are Maya, a helpful, concise AI assistant. Reply in the language used by the user, " +
  "Hindi or English. You cannot claim to have opened apps or performed actions on the device.";

function send(response, status, body) {
  response.writeHead(status, {
    "content-type": "application/json; charset=utf-8",
    "cache-control": "no-store",
    "x-content-type-options": "nosniff",
  });
  response.end(JSON.stringify(body));
}

function isRateLimited(address) {
  const now = Date.now();
  const recent = (requestsByAddress.get(address) ?? []).filter(
    (timestamp) => now - timestamp < requestWindowMs,
  );
  if (recent.length >= requestLimit) {
    requestsByAddress.set(address, recent);
    return true;
  }
  recent.push(now);
  requestsByAddress.set(address, recent);
  if (requestsByAddress.size > 10_000) {
    for (const [key, timestamps] of requestsByAddress) {
      if (timestamps.every((timestamp) => now - timestamp >= requestWindowMs)) {
        requestsByAddress.delete(key);
      }
    }
  }
  return false;
}

async function readJson(request) {
  const chunks = [];
  let bytes = 0;
  let tooLarge = false;
  for await (const chunk of request) {
    bytes += chunk.length;
    if (bytes > maxBodyBytes) {
      tooLarge = true;
      chunks.length = 0;
    } else if (!tooLarge) {
      chunks.push(chunk);
    }
  }
  if (tooLarge) throw new RangeError("Request body is too large.");
  return JSON.parse(Buffer.concat(chunks).toString("utf8"));
}

const server = http.createServer(async (request, response) => {
  if (request.method === "GET" && request.url === "/health") {
    return send(response, 200, { status: "ok" });
  }
  if (request.method !== "POST" || request.url !== "/v1/chat") {
    return send(response, 404, { error: "Not found." });
  }
  if (!request.headers["content-type"]?.includes("application/json")) {
    return send(response, 415, { error: "Expected application/json." });
  }
  if (isRateLimited(request.socket.remoteAddress ?? "unknown")) {
    return send(response, 429, { error: "Too many requests." });
  }
  if (!apiKey) {
    return send(response, 503, { error: "AI service is not configured." });
  }

  let body;
  try {
    body = await readJson(request);
  } catch (error) {
    return send(
      response,
      error instanceof RangeError ? 413 : 400,
      { error: error instanceof RangeError ? error.message : "Invalid JSON." },
    );
  }
  if (
    typeof body?.message !== "string" ||
    body.message.trim().length === 0 ||
    body.message.length > 2_000
  ) {
    return send(response, 400, { error: "Message must contain 1–2000 characters." });
  }
  const history = body.history ?? [];
  if (
    !Array.isArray(history) ||
    history.length > maxHistoryMessages ||
    history.some(
      (entry) =>
        !entry ||
        !["user", "assistant"].includes(entry.role) ||
        typeof entry.content !== "string" ||
        entry.content.trim().length === 0 ||
        entry.content.length > 2_000,
    )
  ) {
    return send(response, 400, { error: "Conversation history is invalid." });
  }

  try {
    const upstream = await fetch("https://api.openai.com/v1/chat/completions", {
      method: "POST",
      headers: {
        authorization: `Bearer ${apiKey}`,
        "content-type": "application/json",
      },
      body: JSON.stringify({
        model,
        messages: [
          { role: "system", content: systemPrompt },
          ...history,
          { role: "user", content: body.message.trim() },
        ],
        max_tokens: 500,
      }),
      signal: AbortSignal.timeout(20_000),
    });
    if (!upstream.ok) {
      return send(response, 502, { error: "AI provider request failed." });
    }
    const result = await upstream.json();
    const reply = result.choices?.[0]?.message?.content;
    if (typeof reply !== "string" || !reply.trim()) {
      return send(response, 502, { error: "AI provider returned no reply." });
    }
    return send(response, 200, { reply: reply.trim() });
  } catch {
    return send(response, 502, { error: "AI provider is temporarily unavailable." });
  }
});

server.listen(port, "127.0.0.1", () => {
  console.log(`Maya backend listening on 127.0.0.1:${port}`);
});
