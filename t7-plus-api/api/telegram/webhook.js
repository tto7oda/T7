import { updateJson, upsertJson } from "../../lib/blob-store.js";
import { sendJson, handleError, methodOnly } from "../../lib/http.js";
import { randomToken, safeEqual, sha256 } from "../../lib/security.js";
import { sendTelegramMessage } from "../../lib/telegram.js";

export default async function handler(req, res) {
  if (!methodOnly(req, res, "POST")) return;
  try {
    const secret = process.env.TELEGRAM_WEBHOOK_SECRET || "";
    const supplied = String(req.headers["x-telegram-bot-api-secret-token"] || "");
    if (!secret || !safeEqual(secret, supplied)) return sendJson(res, 401, { ok: false });
    const message = req.body?.message;
    const text = String(message?.text || "");
    const fromId = message?.from?.id;
    const chatId = message?.chat?.id;
    if (!chatId) return sendJson(res, 200, { ok: true });
    // Pairing is deliberately limited to private chats.
    if (message?.chat?.type !== "private" || String(chatId) !== String(fromId)) {
      return sendJson(res, 200, { ok: true });
    }
    const match = text.match(/^\/start(?:@\w+)?\s+pair_([A-Za-z0-9_-]{30,50})$/);
    if (!match || !fromId) {
      if (text.startsWith("/start")) {
        await sendTelegramMessage(chatId, "Чтобы привязать аккаунт, откройте ссылку подключения из приложения T7. Не отправляйте промокод в этот чат.");
      }
      return sendJson(res, 200, { ok: true });
    }

    const token = match[1];
    const path = "pairings/" + sha256(token) + ".json";
    const proposedSessionToken = randomToken();
    const updated = await updateJson(path, current => {
      const expires = Date.parse(current.expiresAt || "");
      if (!Number.isFinite(expires) || expires <= Date.now()) return undefined;
      if (current.telegramUserId && String(current.telegramUserId) !== String(fromId)) return undefined;
      if (current.telegramUserId) return undefined;
      return {
        ...current,
        telegramUserId: String(fromId),
        pairedAt: new Date().toISOString(),
        expiresAt: new Date(Date.now() + 60 * 60 * 1000).toISOString(),
        sessionToken: proposedSessionToken,
        sessionReady: false,
        sessionTokenDeliveredAt: null
      };
    });

    if (updated?.telegramUserId && String(updated.telegramUserId) === String(fromId) && updated.sessionToken) {
      const sessionHash = sha256(updated.sessionToken);
      await upsertJson("sessions/" + sessionHash + ".json", {
        telegramUserId: String(fromId),
        createdAt: new Date().toISOString(),
        expiresAt: new Date(Date.now() + 180 * 24 * 60 * 60 * 1000).toISOString()
      }, current => undefined, 8, { ttlDays: 181 });
      const ready = await updateJson(path, current => current.sessionReady
        ? undefined
        : { ...current, sessionReady: true });
      if (ready?.sessionReady) {
        await sendTelegramMessage(chatId, "Telegram-аккаунт привязан к T7 Plus. Вернитесь в приложение T7, дождитесь подтверждения и активируйте персональный промокод.");
      }
    } else if (updated?.telegramUserId && String(updated.telegramUserId) === String(fromId) && updated.sessionReady) {
      await sendTelegramMessage(chatId, "Этот Telegram-аккаунт уже привязан к T7 Plus. Вернитесь в приложение.");
    } else {
      await sendTelegramMessage(chatId, "Ссылка привязки истекла или уже использована другим аккаунтом. Создайте новую ссылку в T7.");
    }
    sendJson(res, 200, { ok: true });
  } catch (error) {
    handleError(res, error);
  }
}