export class HttpError extends Error {
  constructor(status, message) {
    super(message);
    this.status = status;
  }
}

export function sendJson(res, status, value) {
  res.statusCode = status;
  res.setHeader("Content-Type", "application/json; charset=utf-8");
  res.setHeader("Cache-Control", "no-store, max-age=0");
  res.end(JSON.stringify(value));
}

export function bodyOf(req) {
  if (req.body && typeof req.body === "object") return req.body;
  if (typeof req.body === "string") {
    try { return JSON.parse(req.body); } catch { return {}; }
  }
  return {};
}

export function queryOf(req, key) {
  const value = req.query?.[key];
  return Array.isArray(value) ? value[0] : value;
}

export function handleError(res, error) {
  if (error instanceof HttpError) {
    return sendJson(res, error.status, { ok: false, error: error.message });
  }
  console.error("[T7 Plus API]", error);
  return sendJson(res, 500, { ok: false, error: "Внутренняя ошибка сервера" });
}

export function methodOnly(req, res, method) {
  if (req.method !== method) {
    sendJson(res, 405, { ok: false, error: "Метод не поддерживается" });
    return false;
  }
  return true;
}