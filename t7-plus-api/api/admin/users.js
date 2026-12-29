import { listBlobs, readJson } from "../../lib/blob-store.js";
import { sendJson, handleError, methodOnly, HttpError } from "../../lib/http.js";
import { requireAdmin } from "../../lib/security.js";

export default async function handler(req, res) {
  if (!methodOnly(req, res, "GET")) return;
  try {
    requireAdmin(req);
    const [sessionResult, entitlementResult] = await Promise.all([
      listBlobs("sessions/", 150),
      listBlobs("entitlements/", 150)
    ]);
    const users = new Map();
    await Promise.all((sessionResult.blobs || []).map(async blob => {
      const session = await readJson(blob.pathname);
      const value = session?.value;
      if (!value?.telegramUserId) return;
      const id = String(value.telegramUserId);
      users.set(id, {
        telegramUserId: id,
        paired: Date.parse(value.expiresAt || "") > Date.now(),
        sessionExpiresAt: value.expiresAt || null,
        active: false,
        expiresAt: null,
        revokedAt: null
      });
    }));
    await Promise.all((entitlementResult.blobs || []).map(async blob => {
      const entitlement = await readJson(blob.pathname);
      const value = entitlement?.value;
      if (!value?.telegramUserId) return;
      const id = String(value.telegramUserId);
      const expiresAt = value.expiresAt || null;
      users.set(id, {
        ...(users.get(id) || { telegramUserId: id, paired: false, sessionExpiresAt: null }),
        active: !value.revokedAt && Date.parse(expiresAt || "") > Date.now(),
        expiresAt,
        revokedAt: value.revokedAt || null
      });
    }));
    const rows = [...users.values()].sort((a, b) => Number(b.active) - Number(a.active) || a.telegramUserId.localeCompare(b.telegramUserId));
    sendJson(res, 200, { ok: true, users: rows });
  } catch (error) {
    handleError(res, error);
  }
}