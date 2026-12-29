import { createHash, randomBytes, timingSafeEqual } from "node:crypto";
import { HttpError } from "./http.js";

export function sha256(value) {
  return createHash("sha256").update(String(value)).digest("hex");
}

export function randomToken() {
  return randomBytes(32).toString("base64url");
}

export function normalizeCode(value) {
  const code = String(value || "").trim().toUpperCase().replace(/\s+/g, "");
  if (!/^T7P-[A-F0-9]{5}(?:-[A-F0-9]{5}){3}$/.test(code)) {
    throw new HttpError(400, "Неверный формат промокода");
  }
  return code;
}

export function newPromoCode() {
  const raw = randomBytes(10).toString("hex").toUpperCase();
  return "T7P-" + raw.slice(0, 5) + "-" + raw.slice(5, 10) + "-" + raw.slice(10, 15) + "-" + raw.slice(15, 20);
}

export function safeEqual(left, right) {
  const a = Buffer.from(String(left || ""));
  const b = Buffer.from(String(right || ""));
  return a.length === b.length && timingSafeEqual(a, b);
}

export function requireAdmin(req) {
  const expected = process.env.T7PLUS_ADMIN_TOKEN;
  if (!expected || expected.length < 32) throw new HttpError(503, "Задайте ключ администратора T7 Plus длиной не менее 32 символов");
  const authorization = String(req.headers.authorization || "");
  const supplied = authorization.replace(/^Bearer\s+/i, "");
  if (!safeEqual(supplied, expected)) throw new HttpError(401, "Нет доступа");
}