/*
 * SQLDelight web worker running SQLite, with the database stored in the Origin Private File System
 * through the "opfs-sahpool" VFS. It answers the messages of SQLDelight's WebWorkerDriver:
 * { id, action, sql, params } in, { id, results: { values } } or { id, error } out.
 *
 * The database file is named after the worker's name. A statement that returns no columns answers
 * with its changed row count as its only value, which WebWorkerDriver reads as the row count.
 *
 * The pool's storage is never deleted when opening fails, so a tab that cannot open it, because
 * another tab of the same origin holds it, leaves that tab's data intact and answers every message
 * with the error instead.
 */
import sqlite3InitModule from "@sqlite.org/sqlite-wasm";

const OPEN_ATTEMPTS = 10;
const OPEN_RETRY_DELAY_MILLIS = 250;

async function openDatabase() {
  const sqlite3 = await sqlite3InitModule();
  let lastError = null;
  for (let attempt = 1; attempt <= OPEN_ATTEMPTS; attempt++) {
    try {
      const pool = await sqlite3.installOpfsSAHPoolVfs({
        preserveOnInitFailure: true,
        forceReinitIfPreviouslyFailed: true,
      });
      return new pool.OpfsSAHPoolDb(`/${self.name || "app.db"}`);
    } catch (error) {
      lastError = error;
      await new Promise((resolve) => setTimeout(resolve, OPEN_RETRY_DELAY_MILLIS * attempt));
    }
  }
  throw lastError;
}

function exec(db, sql, params) {
  const columnNames = [];
  const values = db.exec({
    sql,
    bind: params && params.length > 0 ? params : undefined,
    rowMode: "array",
    returnValue: "resultRows",
    columnNames,
  });
  return columnNames.length > 0 ? { columns: columnNames, values } : { values: [[db.changes()]] };
}

function run(db, data) {
  switch (data && data.action) {
    case "exec":
      if (!data.sql) throw new Error("exec: Missing query string");
      return exec(db, data.sql, data.params);
    case "begin_transaction":
      db.exec("BEGIN TRANSACTION;");
      return { values: [] };
    case "end_transaction":
      db.exec("END TRANSACTION;");
      return { values: [] };
    case "rollback_transaction":
      db.exec("ROLLBACK TRANSACTION;");
      return { values: [] };
    default:
      throw new Error(`Unsupported action: ${data && data.action}`);
  }
}

const database = openDatabase();

self.onmessage = (event) => {
  const data = event.data;
  database
    .then((db) => postMessage({ id: data.id, results: run(db, data) }))
    .catch((error) => postMessage({ id: data.id, error: { name: error && error.name, message: String(error && error.message || error) } }));
};
