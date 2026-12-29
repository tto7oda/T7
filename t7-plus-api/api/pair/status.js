import { readJson, updateJson } from "../../lib/blob-store.js";
import { sendJson, handleError, methodOnly, bodyOf, HttpError } from "../../lib/http.js";
import { sha256 } from "../../lib/security.js";

export default async function handler(req, res) {
  if (!methodOnly(req, res, "POST")) return;
  try {
    const body = bodyOf(req);
    const token = String(body.token || "");
    const deliveryKey = String(body.deliveryKey || "");
    if (!token) throw new HttpError(400, "Не передан токен привязки");
    if (!/^[a-f0-9]{32}$/i.test(deliveryKey)) throw new HttpError(400, "Не передан ключ доставки");
    const path = "pairings/" + sha256(token) + ".json";
    const record = await readJson(path);
    if (!record) throw new HttpError(404, "Ссылка привязки не найдена");
    const expires = Date.parse(record.value.expiresAt || "");
    if (!Number.isFinite(expires) || expires <= Date.now()) {
      throw new HttpError(410, "Ссылка привязки истекла. Создайте новую");
    }
    if (!record.value.telegramUserId || !record.value.sessionReady) {
      sendJson(res, 200, { ok: true, paired: false, telegramUserId: null, sessionToken: null, expiresAt: record.value.expiresAt });
      return;
    }

    // A client delivery key makes the hand-off retry-safe: a lost HTTP
    // response can be retried by the same app, while a different app cannot
    // claim the same long-lived session.
    const deliveryKeyHash = sha256(deliveryKey);
    let deliveredToken = null;
    const updated = await updateJson(path, current => {
      deliveredToken = null;
      if (!current.telegramUserId || !current.sessionReady || !current.sessionToken) return undefined;
      if (current.sessionTokenDeliveryKeyHash) {
        if (current.sessionTokenDeliveryKeyHash !== deliveryKeyHash) return undefined;
        deliveredToken = current.sessionToken;
        return undefined;
      }
      deliveredToken = current.sessionToken;
      return {
        ...current,
        sessionTokenDeliveryKeyHash: deliveryKeyHash,
        sessionTokenDeliveredAt: new Date().toISOString()
      };
    });
    if (!deliveredToken) throw new HttpError(409, "Ссылка уже привязана к другому приложению");
    sendJson(res, 200, {
      ok: true,
      paired: true,
      telegramUserId: String(updated?.telegramUserId || record.value.telegramUserId),
      sessionToken: deliveredToken,
      expiresAt: updated?.expiresAt || record.value.expiresAt
    });
  } catch (error) {
    handleError(res, error);
  }
}