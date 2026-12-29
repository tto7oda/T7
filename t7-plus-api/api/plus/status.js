import { readJson } from "../../lib/blob-store.js";
import { sendJson, handleError, methodOnly, queryOf, HttpError } from "../../lib/http.js";
import { sha256 } from "../../lib/security.js";

export default async function handler(req, res) {
  if (!methodOnly(req, res, "GET")) return;
  try {
    const token = String(queryOf(req, "sessionToken") || "");
    if (!token) throw new HttpError(400, "Не передан токен привязки");
    const session = await readJson("sessions/" + sha256(token) + ".json");
    if (!session || !session.value.telegramUserId) throw new HttpError(403, "Telegram-аккаунт не привязан");
    const sessionExpiry = Date.parse(session.value.expiresAt || "");
    if (!Number.isFinite(sessionExpiry) || sessionExpiry <= Date.now()) throw new HttpError(410, "Сессия устарела");
    const userId = String(session.value.telegramUserId);
    const record = await readJson("entitlements/" + userId + ".json");
    const value = record?.value;
    const active = Boolean(value && !value.revokedAt && Date.parse(value.expiresAt || "") > Date.now());
    sendJson(res, 200, {
      ok: true,
      active,
      telegramUserId: userId,
      expiresAt: value?.expiresAt || null,
      daysLeft: active ? Math.max(0, Math.ceil((Date.parse(value.expiresAt) - Date.now()) / 86400000)) : 0
    });
  } catch (error) {
    handleError(res, error);
  }
}