// What travels through the mailbox, and the checks on everything Claude writes.
// The phone checks it all again and applies nothing before the owner accepts it.

export interface Lesson { id: string; title: string; done: boolean; review?: boolean; question?: string }
export interface Course { id: string; title: string; goal?: string; role?: string; lessons: Lesson[] }
export interface Skill { id: string; name: string; current: number; target: number; evidence?: string }
export interface Snapshot {
  v: number; today: string; zone: string; courses: Course[]; skills: Skill[];
  sessions: Record<string, string | number | null>[]; days: Record<string, string | number>[]; studyGoalMinPerWeek: number; studiedMinLast7Days: number;
  /** The phone's study file in Markdown: what every study chat covered, whichever assistant it was with. */
  studyFile?: string;
}

export type Suggestion =
  | { kind: 'lesson'; courseId: string; lessonId: string; status: 'done' | 'review'; question?: string }
  | { kind: 'skill'; skillId: string; level: number; evidence: string }
  | { kind: 'session'; title: string; date: string; time?: string; minutes: number; courseId?: string; why?: string }
  | { kind: 'course'; title: string; goal?: string; lessons: string[] }
  | { kind: 'note'; title: string; summary: string; unclear: string[]; courseId?: string };

export class InputError extends Error {}

const MAX_PER_CALL = 30;

function text(v: unknown, field: string, max: number, required = true): string | undefined {
  if (v === undefined || v === null || v === '') {
    if (required) throw new InputError(`${field} is required.`);
    return undefined;
  }
  if (typeof v !== 'string') throw new InputError(`${field} must be text.`);
  const t = v.replace(/[\u0000-\u001f\u007f]+/g, ' ').trim();
  if (!t && required) throw new InputError(`${field} is required.`);
  if (t.length > max) throw new InputError(`${field} is longer than ${max} characters.`);
  return t || undefined;
}

function list(v: unknown, field: string): Record<string, unknown>[] {
  if (v === undefined || v === null) return [];
  if (!Array.isArray(v) || v.some((x) => typeof x !== 'object' || x === null)) throw new InputError(`${field} must be a list of objects.`);
  if (v.length > MAX_PER_CALL) throw new InputError(`${field} has more than ${MAX_PER_CALL} entries.`);
  return v as Record<string, unknown>[];
}

function whole(v: unknown, field: string, min: number, max: number): number {
  if (typeof v !== 'number' || !Number.isInteger(v) || v < min || v > max) throw new InputError(`${field} must be a whole number from ${min} to ${max}.`);
  return v;
}

const dayNumber = (iso: string) => Date.parse(`${iso}T00:00:00Z`) / 86_400_000;

function date(v: unknown, today: string): string {
  const s = text(v, 'date', 10)!;
  const n = /^\d{4}-\d{2}-\d{2}$/.test(s) ? dayNumber(s) : NaN;
  if (Number.isNaN(n) || new Date(n * 86_400_000).toISOString().slice(0, 10) !== s) throw new InputError(`date "${s}" is not a real YYYY-MM-DD date.`);
  const ahead = n - dayNumber(today);
  if (ahead < 0 || ahead > 60) throw new InputError(`date ${s} must be from ${today} to 60 days later.`);
  return s;
}

export function progress(args: Record<string, unknown>, snap: Snapshot): Suggestion[] {
  const out: Suggestion[] = [];
  for (const l of list(args.lessons, 'lessons')) {
    const course = snap.courses.find((c) => c.id === l.courseId);
    if (!course) throw new InputError(`No course has the id ${JSON.stringify(l.courseId)}. Call read_study for the ids.`);
    const lesson = course.lessons.find((x) => x.id === l.lessonId);
    if (!lesson) throw new InputError(`"${course.title}" has no lesson with the id ${JSON.stringify(l.lessonId)}. Call read_study for the ids.`);
    if (l.status !== 'done' && l.status !== 'review') throw new InputError('status must be "done" or "review".');
    out.push({ kind: 'lesson', courseId: course.id, lessonId: lesson.id, status: l.status, question: text(l.question, 'question', 300, false) });
  }
  for (const s of list(args.skills, 'skills')) {
    const skill = snap.skills.find((x) => x.id === s.skillId);
    if (!skill) throw new InputError(`No skill has the id ${JSON.stringify(s.skillId)}. Call read_study for the ids.`);
    out.push({ kind: 'skill', skillId: skill.id, level: whole(s.level, 'level', 1, 5), evidence: text(s.evidence, 'evidence', 300)! });
  }
  for (const n of list(args.notes, 'notes')) {
    if (n.courseId !== undefined && !snap.courses.some((c) => c.id === n.courseId)) throw new InputError(`No course has the id ${JSON.stringify(n.courseId)}. Call read_study for the ids.`);
    const unclear = n.unclear === undefined ? [] : n.unclear;
    if (!Array.isArray(unclear) || unclear.length > 20) throw new InputError('unclear must be a list of up to 20 points.');
    out.push({ kind: 'note', title: text(n.title, 'title', 160)!, summary: text(n.summary, 'summary', 2000)!, unclear: unclear.map((u) => text(u, 'unclear point', 300)!), courseId: n.courseId as string | undefined });
  }
  if (!out.length) throw new InputError('Give at least one lesson, skill or note.');
  return out;
}

export function plan(args: Record<string, unknown>, snap: Snapshot, today: string): Suggestion[] {
  const out: Suggestion[] = [];
  for (const c of list(args.newCourses, 'newCourses')) {
    const lessons = c.lessons === undefined ? [] : c.lessons;
    if (!Array.isArray(lessons) || lessons.length > 100) throw new InputError('lessons must be a list of up to 100 titles.');
    out.push({ kind: 'course', title: text(c.title, 'title', 120)!, goal: text(c.goal, 'goal', 300, false), lessons: lessons.map((t) => text(t, 'lesson title', 160)!) });
  }
  for (const s of list(args.sessions, 'sessions')) {
    if (s.courseId !== undefined && !snap.courses.some((c) => c.id === s.courseId)) throw new InputError(`No course has the id ${JSON.stringify(s.courseId)}. Call read_study for the ids.`);
    const time = text(s.time, 'time', 5, false);
    if (time && !/^([01]\d|2[0-3]):[0-5]\d$/.test(time)) throw new InputError('time must look like 20:30.');
    out.push({
      kind: 'session', title: text(s.title, 'title', 160)!, date: date(s.date, today), time,
      minutes: whole(s.minutes, 'minutes', 5, 480), courseId: s.courseId as string | undefined, why: text(s.why, 'why', 300, false),
    });
  }
  if (!out.length) throw new InputError('Give at least one session or new course.');
  return out;
}

/** The date where the phone is, so a summary sent yesterday does not shift the plan. */
export function localDate(zone: string, now = new Date()): string {
  try {
    return new Intl.DateTimeFormat('en-CA', { timeZone: zone, year: 'numeric', month: '2-digit', day: '2-digit' }).format(now);
  } catch { return now.toISOString().slice(0, 10); }
}

export function isSnapshot(v: unknown): v is Snapshot {
  const s = v as Snapshot;
  return typeof s === 'object' && s !== null && s.v === 1 && /^\d{4}-\d{2}-\d{2}$/.test(s.today) && typeof s.zone === 'string' && ['undefined', 'string'].includes(typeof s.studyFile) &&
    Array.isArray(s.skills) && Array.isArray(s.courses) && s.courses.every((c) => typeof c?.id === 'string' && Array.isArray(c.lessons));
}
