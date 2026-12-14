// The Firestore REST wire format for the seed: a document's fields, and a create write with its server times.
import { SERVER_TIME } from './generate.mjs';

export function encode(value) {
  if (typeof value === 'string') return { stringValue: value };
  if (typeof value === 'boolean') return { booleanValue: value };
  if (Number.isInteger(value)) return { integerValue: String(value) };
  if (Array.isArray(value)) return { arrayValue: { values: value.map(encode) } };
  if (value && typeof value === 'object' && value !== SERVER_TIME) return { mapValue: { fields: fields(value) } };
  throw new Error(`Cannot encode ${String(value)}`);
}

// A document's fields; the server-time ones leave `fields` and become transforms (see `write`).
export function fields(data) {
  return Object.fromEntries(Object.entries(data).filter(([, v]) => v !== SERVER_TIME).map(([k, v]) => [k, encode(v)]));
}

// A create of `path`, whose top-level SERVER_TIME fields are set to the request time.
export function write(project, path, data) {
  const times = Object.entries(data).filter(([, v]) => v === SERVER_TIME).map(([k]) => k);
  return {
    update: { name: `projects/${project}/databases/(default)/documents/${path}`, fields: fields(data) },
    currentDocument: { exists: false },
    updateTransforms: times.map((fieldPath) => ({ fieldPath, setToServerValue: 'REQUEST_TIME' })),
  };
}
