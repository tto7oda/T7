import { list, readJson } from "../../lib/blob-store.js";
import { sendJson, handleError, methodOnly, HttpError } from "../../lib/http.js";
import { requireAdmin } from "../../lib/security.js";

export default async function handler(req, res) {
  if (!methodOnly(req, res, "GET")) return;
  try {
    requireAdmin(req);
    const result = await list({ prefix: "entitlements/", limit: 150 });
    const users = [];
    for (const blob of result.blobs || []) {
      const record = await readJson(blob.pathname);
      if (!record) continue;
      const value = record.value;
      users.push({
        telegramUserId: String(value.telegramUserId || blob.pathname.split("/").pop().replace(".json", "")),
        expiresAt: value.expiresAt || null,
        active: Boolean(!value.revokedAt && Date.parse(value.expiresAt || "") > Date.now()),
        revokedAt: value.revokedAt || null
      });
    }
    users.sort((a, b) => String(b.expiresAt || "").localeCompare(String(a.expiresAt || "")));
    sendJson(res, 200, { ok: true, users });
  } catch (error) {
    handleError(res, error);
  }
}