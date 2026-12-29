import { readJson, updateJson, upsertJson } from "../../lib/blob-store.js";
import { sendJson, handleError, methodOnly, bodyOf, HttpError } from "../../lib/http.js";
import { normalizeCode, sha256 } from "../../lib/security.js";

export default async function handler(req, res) {
  if (!methodOnly(req, res, "POST")) return;
  try {
    const body = bodyOf(req);
    const token = String(body.sessionToken || "");
    const code = normalizeCode(body.code);
    if (!token) throw new HttpError(400, "Сначала подключите Telegram-аккаунт");
    const session = await readJson("sessions/" + sha256(token) + ".json");
    if (!session || !session.value.telegramUserId) throw new HttpError(403, "Сначала подтвердите аккаунт через Telegram-бота");
    const sessionExpiry = Date.parse(session.value.expiresAt || "");
    if (!Number.isFinite(sessionExpiry) || sessionExpiry <= Date.now()) throw new HttpError(410, "Сессия истекла. Подключите аккаунт заново");

    const userId = String(session.value.telegramUserId);
    const codeHash = sha256(code);
    const codePath = "codes/" + codeHash + ".json";
    const codeRecord = await readJson(codePath);
    if (!codeRecord) throw new HttpError(404, "Промокод не найден");
    const initial = codeRecord.value;
    if (initial.boundTelegramUserId && String(initial.boundTelegramUserId) !== userId) {
      throw new HttpError(403, "Этот промокод выпущен для другого Telegram-аккаунта");
    }
    if (initial.revokedAt) throw new HttpError(410, "Промокод отозван");
    if (initial.expiresAt && Date.parse(initial.expiresAt) <= Date.now()) throw new HttpError(410, "Срок действия промокода истёк");
    if (initial.redeemedBy && String(initial.redeemedBy) !== userId) throw new HttpError(409, "Промокод уже активирован другим аккаунтом");

    const claimed = await updateJson(codePath, current => {
      if (current.boundTelegramUserId && String(current.boundTelegramUserId) !== userId) {
        throw new HttpError(403, "Этот промокод выпущен для другого Telegram-аккаунта");
      }
      if (current.revokedAt) throw new HttpError(410, "Промокод отозван");
      if (current.expiresAt && Date.parse(current.expiresAt) <= Date.now()) throw new HttpError(410, "Срок действия промокода истёк");
      if (current.redeemedBy && String(current.redeemedBy) !== userId) throw new HttpError(409, "Промокод уже активирован другим аккаунтом");
      if (current.redeemedBy) return undefined;
      return { ...current, redeemedBy: userId, redeemedAt: new Date().toISOString(), grantStatus: "pending" };
    });
    if (!claimed) throw new HttpError(404, "Промокод не найден");

    const entitlementPath = "entitlements/" + userId + ".json";
    const now = Date.now();
    const durationMs = Number(claimed.durationDays) * 24 * 60 * 60 * 1000;
    if (!Number.isFinite(durationMs) || durationMs <= 0) throw new HttpError(500, "У промокода некорректный срок");
    const entitlement = await upsertJson(entitlementPath, {
      telegramUserId: userId,
      expiresAt: new Date(now + durationMs).toISOString(),
      updatedAt: new Date(now).toISOString(),
      revokedAt: null,
      appliedCodes: [codeHash]
    }, current => {
      const appliedCodes = Array.isArray(current.appliedCodes) ? current.appliedCodes : [];
      if (appliedCodes.includes(codeHash)) return undefined;
      const currentExpiry = Date.parse(current.expiresAt || "");
      const base = current.revokedAt ? now : (Number.isFinite(currentExpiry) ? Math.max(now, currentExpiry) : now);
      return {
        ...current,
        telegramUserId: userId,
        expiresAt: new Date(base + durationMs).toISOString(),
        updatedAt: new Date(now).toISOString(),
        revokedAt: null,
        appliedCodes: [...appliedCodes, codeHash]
      };
    });

    await updateJson(codePath, current => current.grantStatus === "complete"
      ? undefined
      : { ...current, grantStatus: "complete" });

    sendJson(res, 200, {
      ok: true,
      active: !entitlement.revokedAt && Date.parse(entitlement.expiresAt) > Date.now(),
      expiresAt: entitlement.expiresAt,
      telegramUserId: userId
    });
  } catch (error) {
    handleError(res, error);
  }
}