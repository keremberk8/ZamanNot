import http from "node:http";
import fs from "node:fs";
import path from "node:path";
import crypto from "node:crypto";
import pino from "pino";
import makeWASocket, {
  DisconnectReason,
  fetchLatestBaileysVersion,
  useMultiFileAuthState
} from "@whiskeysockets/baileys";
import { mapBaileysMessage } from "./lib/messageMapper.js";

const PORT = Number(process.env.PORT || 8787);
const HOST = process.env.HOST || "0.0.0.0";
const DATA_DIR = path.resolve(process.env.DATA_DIR || "./data");
const AUTH_DIR = path.join(DATA_DIR, "auth");
const MAX_BUFFER = 500;
const startedAtMillis = Date.now();

fs.mkdirSync(AUTH_DIR, { recursive: true });

// Ensure a persistent random BRIDGE_TOKEN if not passed via environment
const tokenFile = path.join(DATA_DIR, "bridge-token.txt");
let BRIDGE_TOKEN = (process.env.BRIDGE_TOKEN || "").trim();
if (!BRIDGE_TOKEN) {
  if (fs.existsSync(tokenFile)) {
    BRIDGE_TOKEN = fs.readFileSync(tokenFile, "utf8").trim();
  } else {
    BRIDGE_TOKEN = crypto.randomBytes(18).toString("hex");
    fs.writeFileSync(tokenFile, BRIDGE_TOKEN, { mode: 0o600 });
  }
}

const logger = pino({ level: process.env.LOG_LEVEL || "warn" });
const groupNameMap = new Map();
const messageBuffer = [];
// Starting from the clock keeps seq increasing across restarts, so the app's saved cursor stays valid
let latestSeq = startedAtMillis;
let socket = null;
let isConnected = false;
let connectedUser = "";

// Messages that arrive while the bridge is down are delivered on reconnect; accept them back to the
// last time we were running (at most 48 h) instead of dropping everything before this start.
const lastSeenFile = path.join(DATA_DIR, "last-seen.txt");
const lastSeenMillis = fs.existsSync(lastSeenFile) ? Number(fs.readFileSync(lastSeenFile, "utf8")) || 0 : 0;
const acceptSinceMillis = lastSeenMillis > 0
  ? Math.min(startedAtMillis, Math.max(lastSeenMillis, startedAtMillis - 48 * 3600_000))
  : startedAtMillis;

setInterval(() => {
  if (!isConnected) return;
  try {
    fs.writeFileSync(lastSeenFile, String(Date.now()));
  } catch (err) {
    console.error("[ZamanNot Bridge] last-seen yazılamadı:", err?.message);
  }
}, 30_000).unref();

function pushMappedMessage(waMsg) {
  // Remember contact names so our own replies land in the same chat as theirs
  const chatId = waMsg?.key?.remoteJid || "";
  const pushName = waMsg?.pushName?.trim();
  if (pushName && !waMsg.key.fromMe && !chatId.endsWith("@g.us") && !groupNameMap.has(chatId)) {
    groupNameMap.set(chatId, pushName);
  }
  const mapped = mapBaileysMessage(waMsg, {
    seq: latestSeq + 1,
    startedAtMillis: acceptSinceMillis,
    groupNameMap
  });
  if (!mapped) return;
  latestSeq = mapped.seq;
  messageBuffer.push(mapped);
  if (messageBuffer.length > MAX_BUFFER) {
    messageBuffer.splice(0, messageBuffer.length - MAX_BUFFER);
  }
}

async function refreshGroupNames(sock) {
  try {
    const groups = await sock.groupFetchAllParticipating();
    for (const [jid, meta] of Object.entries(groups || {})) {
      if (meta?.subject) {
        groupNameMap.set(jid, meta.subject);
      }
    }
  } catch {
    // Non-fatal: individual message push updates group cache lazily
  }
}

async function connectWhatsApp() {
  const { state, saveCreds } = await useMultiFileAuthState(AUTH_DIR);
  const { version } = await fetchLatestBaileysVersion();

  // Strictly READ-ONLY socket: never calls sendMessage anywhere.
  const sock = makeWASocket({
    version,
    logger,
    auth: state,
    printQRInTerminal: false,
    syncFullHistory: false,
    markOnlineOnConnect: false
  });
  socket = sock;

  sock.ev.on("creds.update", saveCreds);

  sock.ev.on("groups.upsert", (groups) => {
    for (const g of groups || []) {
      if (g?.id && g?.subject) groupNameMap.set(g.id, g.subject);
    }
  });

  sock.ev.on("groups.update", (updates) => {
    for (const g of updates || []) {
      if (g?.id && g?.subject) groupNameMap.set(g.id, g.subject);
    }
  });

  sock.ev.on("contacts.upsert", (contacts) => {
    for (const c of contacts || []) {
      if (c?.id && c?.name) groupNameMap.set(c.id, c.name);
    }
  });

  sock.ev.on("chats.upsert", (chats) => {
    for (const c of chats || []) {
      if (c?.id && c?.name) groupNameMap.set(c.id, c.name);
    }
  });

  sock.ev.on("connection.update", async (update) => {
    const { connection, lastDisconnect } = update;
    if (connection === "open") {
      isConnected = true;
      connectedUser = sock.user?.name || sock.user?.id?.split(":")[0] || "WhatsApp";
      console.log(`[ZamanNot Bridge] Bağlandı: ${connectedUser} (salt-okunur mod)`);
      await refreshGroupNames(sock);
    } else if (connection === "close") {
      isConnected = false;
      connectedUser = "";
      const code = lastDisconnect?.error?.output?.statusCode;
      if (code === DisconnectReason.loggedOut) {
        console.log("[ZamanNot Bridge] Oturum kapatıldı. Yeniden eşleştirme gerekiyor.");
      } else {
        setTimeout(() => {
          connectWhatsApp().catch((err) => console.error("[ZamanNot Bridge] Yeniden bağlanma hatası:", err?.message));
        }, 4000);
      }
    }
  });

  sock.ev.on("messages.upsert", async ({ messages, type }) => {
    if (type !== "notify" && type !== "append") return;
    for (const msg of messages || []) {
      const chatId = msg?.key?.remoteJid || "";
      if (chatId.endsWith("@g.us") && !groupNameMap.has(chatId)) {
        try {
          const meta = await sock.groupMetadata(chatId);
          if (meta?.subject) groupNameMap.set(chatId, meta.subject);
        } catch {
          // Ignore metadata fetch failure
        }
      }
      pushMappedMessage(msg);
    }
  });
}

function sendJson(res, status, data) {
  const payload = JSON.stringify(data);
  res.writeHead(status, {
    "Content-Type": "application/json; charset=utf-8",
    "Content-Length": Buffer.byteLength(payload)
  });
  res.end(payload);
}

function isAuthorized(req) {
  const authHeader = req.headers.authorization || "";
  if (!authHeader.startsWith("Bearer ")) return false;
  const supplied = authHeader.slice(7).trim();
  if (!supplied || supplied.length !== BRIDGE_TOKEN.length) return false;
  return crypto.timingSafeEqual(Buffer.from(supplied), Buffer.from(BRIDGE_TOKEN));
}

function readJsonBody(req) {
  return new Promise((resolve, reject) => {
    let raw = "";
    req.on("data", (chunk) => {
      raw += chunk;
      if (raw.length > 64 * 1024) {
        reject(new Error("Payload too large"));
      }
    });
    req.on("end", () => {
      if (!raw) return resolve({});
      try {
        resolve(JSON.parse(raw));
      } catch {
        reject(new Error("Geçersiz JSON"));
      }
    });
    req.on("error", reject);
  });
}

const server = http.createServer(async (req, res) => {
  const url = new URL(req.url || "/", `http://${req.headers.host || "localhost"}`);

  if (req.method === "GET" && url.pathname === "/health") {
    return sendJson(res, 200, { ok: true, connected: isConnected });
  }

  if (!isAuthorized(req)) {
    return sendJson(res, 401, { error: "Yetkisiz istek. BRIDGE_TOKEN kontrol et." });
  }

  if (req.method === "GET" && url.pathname === "/api/status") {
    return sendJson(res, 200, {
      connected: isConnected,
      user: connectedUser,
      latestSeq,
      bufferedCount: messageBuffer.length,
      startedAtMillis,
      readOnly: true
    });
  }

  if (req.method === "GET" && url.pathname === "/api/messages") {
    const since = Number(url.searchParams.get("since") || "0");
    const items = messageBuffer.filter((m) => m.seq > since);
    return sendJson(res, 200, {
      connected: isConnected,
      latestSeq,
      messages: items
    });
  }

  if (req.method === "POST" && url.pathname === "/api/pair") {
    try {
      const body = await readJsonBody(req);
      const phone = String(body.phoneNumber || "").replace(/\D/g, "");
      if (phone.length < 10) {
        return sendJson(res, 400, { error: "Telefon numarasını ülke koduyla gir (ör. 905551234567)." });
      }
      if (!socket) {
        await connectWhatsApp();
      }
      if (isConnected) {
        return sendJson(res, 200, { alreadyConnected: true, user: connectedUser });
      }
      const code = await socket.requestPairingCode(phone);
      const formatted = code && code.length === 8 ? `${code.slice(0, 4)}-${code.slice(4)}` : code;
      return sendJson(res, 200, { code: formatted });
    } catch (err) {
      return sendJson(res, 500, { error: err?.message || "Eşleştirme kodu alınamadı." });
    }
  }

  if (req.method === "POST" && url.pathname === "/api/logout") {
    try {
      await socket?.logout();
    } catch {
      // Ignore logout failure
    }
    fs.rmSync(AUTH_DIR, { recursive: true, force: true });
    fs.mkdirSync(AUTH_DIR, { recursive: true });
    isConnected = false;
    connectedUser = "";
    messageBuffer.length = 0;
    setTimeout(() => {
      connectWhatsApp().catch(() => {});
    }, 1000);
    return sendJson(res, 200, { ok: true });
  }

  return sendJson(res, 404, { error: "Endpoint bulunamadı." });
});

server.listen(PORT, HOST, () => {
  console.log(`[ZamanNot Bridge] http://${HOST}:${PORT} üzerinde çalışıyor (Salt-Okunur).`);
  console.log(`[ZamanNot Bridge] BRIDGE_TOKEN: ${BRIDGE_TOKEN}`);
  connectWhatsApp().catch((err) => {
    console.error("[ZamanNot Bridge] Başlangıç bağlantı hatası:", err?.message);
  });
});
