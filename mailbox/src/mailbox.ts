import { DurableObject } from 'cloudflare:workers';
import type { Snapshot, Suggestion } from './model.ts';

const CODE_ALPHABET = 'ABCDEFGHJKMNPQRSTUVWXYZ23456789'; // no 0/O, 1/I/L
const CODE_MS = 10 * 60_000;
const CODE_TRIES = 5;
export const MAX_WAITING = 200;

/** The owner's one mailbox: the latest study summary and the suggestions the phone has not taken yet. */
export class Mailbox extends DurableObject {
  constructor(ctx: DurableObjectState, env: unknown) {
    super(ctx, env as never);
    this.tables();
  }

  private tables() {
    this.ctx.storage.sql.exec('CREATE TABLE IF NOT EXISTS state (k TEXT PRIMARY KEY, v TEXT NOT NULL)');
    this.ctx.storage.sql.exec('CREATE TABLE IF NOT EXISTS waiting (id TEXT PRIMARY KEY, at INTEGER NOT NULL, body TEXT NOT NULL)');
  }

  private read<T>(k: string): T | null {
    const row = this.ctx.storage.sql.exec<{ v: string }>('SELECT v FROM state WHERE k = ?', k).toArray()[0];
    return row ? (JSON.parse(row.v) as T) : null;
  }
  private write(k: string, v: unknown) {
    this.ctx.storage.sql.exec('INSERT INTO state (k, v) VALUES (?, ?) ON CONFLICT (k) DO UPDATE SET v = excluded.v', k, JSON.stringify(v));
  }

  /** From the phone: store the summary, drop what it has saved, hand over the rest. */
  sync(snapshot: Snapshot | null, taken: string[]) {
    if (snapshot) { this.write('snapshot', snapshot); this.write('snapshotAt', Date.now()); }
    for (const id of taken) this.ctx.storage.sql.exec('DELETE FROM waiting WHERE id = ?', id);
    return this.waiting();
  }

  private waiting() {
    return this.ctx.storage.sql.exec<{ id: string; at: number; body: string }>('SELECT id, at, body FROM waiting ORDER BY at, rowid').toArray()
      .map((r) => ({ ...(JSON.parse(r.body) as Suggestion), id: r.id, at: r.at }));
  }

  study() {
    return { snapshot: this.read<Snapshot>('snapshot'), at: this.read<number>('snapshotAt'), waiting: this.waiting() };
  }

  add(items: Suggestion[]): { added: number; full: boolean } {
    const have = new Set(this.waiting().map(({ id, at, ...body }) => JSON.stringify(body)));
    const fresh = items.filter((i) => !have.has(JSON.stringify(i)));
    if (have.size + fresh.length > MAX_WAITING) return { added: 0, full: true };
    for (const i of fresh) this.ctx.storage.sql.exec('INSERT INTO waiting (id, at, body) VALUES (?, ?, ?)', crypto.randomUUID(), Date.now(), JSON.stringify(i));
    return { added: fresh.length, full: false };
  }

  newCode(): { code: string; minutes: number } {
    const bytes = crypto.getRandomValues(new Uint8Array(64));
    // Skip bytes that would make some letters likelier than others.
    const limit = 256 - (256 % CODE_ALPHABET.length);
    const code = [...bytes].filter((b) => b < limit).slice(0, 8).map((b) => CODE_ALPHABET[b % CODE_ALPHABET.length]).join('');
    this.write('code', { code, until: Date.now() + CODE_MS, tries: 0 });
    return { code, minutes: CODE_MS / 60_000 };
  }

  /** Works once, for ten minutes, and dies after five wrong guesses. */
  useCode(given: string): boolean {
    const c = this.read<{ code: string; until: number; tries: number }>('code');
    if (!c || c.until < Date.now() || c.tries >= CODE_TRIES) return false;
    if (given.toUpperCase().replace(/[^A-Z0-9]/g, '') !== c.code) { this.write('code', { ...c, tries: c.tries + 1 }); return false; }
    this.ctx.storage.sql.exec("DELETE FROM state WHERE k = 'code'");
    return true;
  }

  /** Sign-ins carry this; wiping changes it, which signs every assistant out. */
  epoch(): string {
    const e = this.read<string>('epoch');
    if (e) return e;
    const fresh = crypto.randomUUID();
    this.write('epoch', fresh);
    return fresh;
  }

  wipe() {
    this.ctx.storage.sql.exec('DELETE FROM waiting');
    this.ctx.storage.sql.exec('DELETE FROM state');
    this.write('epoch', crypto.randomUUID());
  }
}
