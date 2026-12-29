import { sendJson, handleError, methodOnly } from "../lib/http.js";

export default async function handler(req, res) {
  if (!methodOnly(req, res, "GET")) return;
  try {
    sendJson(res, 200, {
      ok: true,
      service: "t7-plus-api",
      storageConfigured: Boolean(process.env.BLOB_STORE_ID || process.env.BLOB_READ_WRITE_TOKEN),
      telegramConfigured: Boolean(process.env.TELEGRAM_BOT_TOKEN && process.env.TELEGRAM_BOT_USERNAME),
      adminConfigured: Boolean(process.env.T7PLUS_ADMIN_TOKEN && process.env.T7PLUS_ADMIN_TOKEN.length >= 32)
    });
  } catch (error) {
    handleError(res, error);
  }
}