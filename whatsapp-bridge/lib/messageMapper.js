/**
 * Pure, testable mapper converting Baileys WAMessage payloads into ZamanNot bridge records.
 * Strictly read-only: extracts text only, skips broadcasts/protocol/stale historical messages.
 */

export function extractTextContent(message) {
  if (!message || typeof message !== "object") return "";
  if (typeof message.conversation === "string" && message.conversation.trim()) {
    return message.conversation.trim();
  }
  if (typeof message.extendedTextMessage?.text === "string" && message.extendedTextMessage.text.trim()) {
    return message.extendedTextMessage.text.trim();
  }
  if (typeof message.imageMessage?.caption === "string" && message.imageMessage.caption.trim()) {
    return message.imageMessage.caption.trim();
  }
  if (typeof message.videoMessage?.caption === "string" && message.videoMessage.caption.trim()) {
    return message.videoMessage.caption.trim();
  }
  if (typeof message.documentMessage?.caption === "string" && message.documentMessage.caption.trim()) {
    return message.documentMessage.caption.trim();
  }
  // Unwrap ephemeral / viewOnce wrappers
  if (message.ephemeralMessage?.message) {
    return extractTextContent(message.ephemeralMessage.message);
  }
  if (message.viewOnceMessage?.message) {
    return extractTextContent(message.viewOnceMessage.message);
  }
  if (message.viewOnceMessageV2?.message) {
    return extractTextContent(message.viewOnceMessageV2.message);
  }
  return "";
}

export function normalizeTimestampMillis(rawTimestamp, fallbackMillis = Date.now()) {
  if (rawTimestamp == null) return fallbackMillis;
  if (typeof rawTimestamp === "number" && Number.isFinite(rawTimestamp)) {
    return rawTimestamp < 1e12 ? Math.round(rawTimestamp * 1000) : Math.round(rawTimestamp);
  }
  if (typeof rawTimestamp === "object" && typeof rawTimestamp.toNumber === "function") {
    const n = rawTimestamp.toNumber();
    return n < 1e12 ? Math.round(n * 1000) : Math.round(n);
  }
  const parsed = Number(rawTimestamp);
  if (Number.isFinite(parsed) && parsed > 0) {
    return parsed < 1e12 ? Math.round(parsed * 1000) : Math.round(parsed);
  }
  return fallbackMillis;
}

export function mapBaileysMessage(waMsg, {
  seq,
  startedAtMillis = 0,
  groupNameMap = new Map(),
  nowMillis = Date.now(),
  maxHistoryGraceMs = 120_000
} = {}) {
  const key = waMsg?.key;
  const chatId = key?.remoteJid || "";
  if (!chatId) return null;

  // Skip statuses, newsletters, and broadcast lists
  if (
    chatId === "status@broadcast" ||
    chatId.endsWith("@broadcast") ||
    chatId.endsWith("@newsletter")
  ) {
    return null;
  }

  const text = extractTextContent(waMsg?.message);
  if (!text) return null;

  const timestampMillis = normalizeTimestampMillis(waMsg?.messageTimestamp, nowMillis);
  // Ignore old messages synced before the bridge started
  if (startedAtMillis > 0 && timestampMillis < startedAtMillis - maxHistoryGraceMs) {
    return null;
  }

  const isGroup = chatId.endsWith("@g.us");
  const fromMe = Boolean(key?.fromMe);
  const fallbackContact = waMsg?.pushName?.trim() || chatId.split("@")[0];
  const groupName = isGroup
    ? (groupNameMap.get(chatId)?.trim() || chatId.split("@")[0])
    : (fromMe ? (groupNameMap.get(chatId)?.trim() || chatId.split("@")[0]) : fallbackContact);

  const senderName = fromMe
    ? "Ben"
    : (waMsg?.pushName?.trim() || (key?.participant ? key.participant.split("@")[0] : groupName));

  return {
    seq,
    chatId,
    groupName,
    senderName,
    text,
    timestampMillis,
    isGroup,
    isArchivedOrMuted: true
  };
}
