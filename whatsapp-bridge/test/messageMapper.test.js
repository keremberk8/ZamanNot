import test from "node:test";
import assert from "node:assert/strict";
import { extractTextContent, mapBaileysMessage } from "../lib/messageMapper.js";

test("extractTextContent handles conversation, extended text, captions and ephemeral wrappers", () => {
  assert.equal(extractTextContent({ conversation: "  Yarın 15:00 toplantı  " }), "Yarın 15:00 toplantı");
  assert.equal(extractTextContent({ extendedTextMessage: { text: "Zoom: https://zoom.us/j/123" } }), "Zoom: https://zoom.us/j/123");
  assert.equal(extractTextContent({ imageMessage: { caption: "Ders 14:00'te" } }), "Ders 14:00'te");
  assert.equal(extractTextContent({ ephemeralMessage: { message: { conversation: "17:00 kesin" } } }), "17:00 kesin");
  assert.equal(extractTextContent({ protocolMessage: { type: 0 } }), "");
});

test("mapBaileysMessage maps group and 1-on-1 messages including archived chats", () => {
  const now = 1_700_000_000_000;
  const groupNameMap = new Map([["120363001@g.us", "Bilgisayarcılar"]]);

  const groupMsg = mapBaileysMessage(
    {
      key: { remoteJid: "120363001@g.us", fromMe: false, participant: "905551112233@s.whatsapp.net" },
      pushName: "Ahmet",
      messageTimestamp: Math.floor(now / 1000),
      message: { conversation: "Yarın 18:00'de toplantı var" }
    },
    { seq: 1, startedAtMillis: now - 10_000, groupNameMap, nowMillis: now }
  );
  assert.equal(groupMsg.seq, 1);
  assert.equal(groupMsg.groupName, "Bilgisayarcılar");
  assert.equal(groupMsg.senderName, "Ahmet");
  assert.equal(groupMsg.isGroup, true);
  assert.equal(groupMsg.isArchivedOrMuted, true);

  const ownReply = mapBaileysMessage(
    {
      key: { remoteJid: "120363001@g.us", fromMe: true },
      messageTimestamp: Math.floor(now / 1000),
      message: { conversation: "Tamam 18:00 olsun" }
    },
    { seq: 2, startedAtMillis: now - 10_000, groupNameMap, nowMillis: now }
  );
  assert.equal(ownReply.senderName, "Ben");
  assert.equal(ownReply.groupName, "Bilgisayarcılar");
});

test("mapBaileysMessage ignores status broadcasts and stale pre-start history", () => {
  const now = 1_700_000_000_000;
  const statusMsg = mapBaileysMessage(
    {
      key: { remoteJid: "status@broadcast" },
      messageTimestamp: Math.floor(now / 1000),
      message: { conversation: "Durum paylaşımı" }
    },
    { seq: 1, startedAtMillis: now, nowMillis: now }
  );
  assert.equal(statusMsg, null);

  const oldMsg = mapBaileysMessage(
    {
      key: { remoteJid: "905551234567@s.whatsapp.net" },
      messageTimestamp: Math.floor((now - 600_000) / 1000),
      message: { conversation: "Eski mesaj" }
    },
    { seq: 1, startedAtMillis: now, nowMillis: now }
  );
  assert.equal(oldMsg, null);
});

test("extractTextContent unwraps captioned documents and edited messages", () => {
  assert.equal(
    extractTextContent({ documentWithCaptionMessage: { message: { documentMessage: { caption: "Sunum 14:00" } } } }),
    "Sunum 14:00"
  );
  assert.equal(extractTextContent({ editedMessage: { message: { conversation: "Toplantı 16:00" } } }), "Toplantı 16:00");
});

test("own and incoming direct messages share one chat name", () => {
  const chat = "905551234567@s.whatsapp.net";
  const opts = { seq: 1, groupNameMap: new Map([[chat, "Ayşe"]]) };
  const incoming = mapBaileysMessage(
    { key: { remoteJid: chat, fromMe: false }, pushName: "Ayşe K.", message: { conversation: "15:00?" } }, opts
  );
  const own = mapBaileysMessage({ key: { remoteJid: chat, fromMe: true }, message: { conversation: "Olur" } }, opts);
  assert.equal(incoming.groupName, "Ayşe");
  assert.equal(own.groupName, incoming.groupName);
});
