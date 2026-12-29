import { get, put, list, BlobPreconditionFailedError } from "@vercel/blob";

const OPTIONS = { access: "private", addRandomSuffix: false, contentType: "application/json" };

export async function listBlobs(prefix, limit = 1000) {
  return list({ prefix, limit });
}

export async function readJson(path) {
  const result = await get(path, { access: "private", useCache: false });
  if (!result || result.statusCode !== 200 || !result.stream) return null;
  const raw = await new Response(result.stream).text();
  return { value: JSON.parse(raw), etag: result.blob.etag };
}

export async function createJson(path, value, extraOptions = {}) {
  return put(path, JSON.stringify(value), { ...OPTIONS, allowOverwrite: false, ...extraOptions });
}

export async function replaceJson(path, etag, value) {
  return put(path, JSON.stringify(value), { ...OPTIONS, allowOverwrite: true, ifMatch: etag });
}

export function isWriteConflict(error) {
  return error instanceof BlobPreconditionFailedError
    || error?.name === "BlobPreconditionFailedError"
    || error?.status === 412
    || error?.statusCode === 412
    || /precondition|already exists/i.test(String(error?.message || ""));
}

export async function updateJson(path, mutate, retries = 8) {
  for (let attempt = 0; attempt < retries; attempt++) {
    const current = await readJson(path);
    if (!current) return null;
    const next = await mutate(current.value);
    if (next === undefined) return current.value;
    try {
      await replaceJson(path, current.etag, next);
      return next;
    } catch (error) {
      if (!isWriteConflict(error)) throw error;
    }
  }
  throw new Error("Запись занята другим запросом, повторите попытку");
}

export async function upsertJson(path, initialValue, mutate, retries = 8, createOptions = {}) {
  for (let attempt = 0; attempt < retries; attempt++) {
    const current = await readJson(path);
    if (!current) {
      try {
        await createJson(path, initialValue, createOptions);
        return initialValue;
      } catch (error) {
        if (!isWriteConflict(error)) throw error;
        continue;
      }
    }
    const next = await mutate(current.value);
    if (next === undefined) return current.value;
    try {
      await replaceJson(path, current.etag, next);
      return next;
    } catch (error) {
      if (!isWriteConflict(error)) throw error;
    }
  }
  throw new Error("Запись занята другим запросом, повторите попытку");
}