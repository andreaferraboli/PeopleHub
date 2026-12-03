/**
 * Tool contro l'EMULATORE di Firestore (progetto demo-ph-mcp, mai dati veri). Si lancia con `npm run test:emu`;
 * senza FIRESTORE_EMULATOR_HOST la suite si salta. Controlla anche il contratto docs/firestore-schema.md:
 * campi di sync, tombstone, letture che escludono i deleted.
 */
import { afterAll, beforeEach, describe, expect, it } from 'vitest';
import { Timestamp } from '../src/firestore/index.js';
import { EMULATOR, makeHarness, testDb, type Harness } from './helpers.js';

const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/;
const NOW = Date.parse('2026-11-02T10:00:00Z');
const DAY = 86_400_000;

describe.skipIf(!EMULATOR)('tool MCP contro Firestore emulator', () => {
  let h: Harness;
  const opened: Harness[] = [];
  beforeEach(async () => {
    h = await makeHarness();
    opened.push(h);
  });
  afterAll(async () => {
    for (const x of opened) await x.close();
  });

  const person = async (args: Record<string, unknown>) => (await h.call('create_person', args)).id as string;

  it('create_person scrive il documento del contratto con i campi di sync', async () => {
    const id = await person({ firstName: ' Giulia ', lastName: 'Rossi', birthday: '1994-11-03', tags: [' amici', 'amici', '', 'calcio'], interests: [{ key: 'Cibo', value: 'Sushi' }, { key: ' ', value: '' }] });
    expect(id).toMatch(UUID);
    const doc = (await h.doc(`people/${id}`))!;
    expect(doc).toMatchObject({
      firstName: 'Giulia',
      lastName: 'Rossi',
      birthday: '1994-11-03',
      notes: '',
      tags: ['amici', 'calcio'],
      interests: [{ key: 'Cibo', value: 'Sushi' }],
      warningDays: null,
      criticalDays: null,
      notificationsEnabled: false,
      birthdayOnly: false,
      checkInDisabled: false,
      isFamily: false,
      gender: null,
      spicyEnabled: false,
      createdAt: NOW,
      lastCheckInAt: null,
      hasPhoto: false,
      updatedAt: NOW,
      deleted: false,
      updatedBy: 'mcp',
    });
    expect(doc.serverUpdatedAt).toBeInstanceOf(Timestamp);
  });

  it('check_in di piu persone: un outingId UUID condiviso, data a mezzogiorno nel fuso, lastCheckInAt aggiornato', async () => {
    const a = await person({ firstName: 'Anna' });
    const b = await person({ firstName: 'Bruno' });
    const r = await h.call('check_in', { personIds: [a, b], date: '2026-10-30', note: 'Pizza' });
    expect(r.outingId).toMatch(UUID);
    expect(r.checkIns).toHaveLength(2);
    const noon = Date.parse('2026-10-30T11:00:00Z'); // 12:00 a Roma (CET)
    for (const c of r.checkIns) {
      expect(await h.doc(`checkIns/${c.id}`)).toMatchObject({ personId: c.personId, at: noon, note: 'Pizza', outingId: r.outingId, deleted: false, updatedBy: 'mcp' });
    }
    expect((await h.doc(`people/${a}`))!.lastCheckInAt).toBe(noon);
    const outings = await h.call('list_outings', {});
    expect(outings.items[0]).toMatchObject({ outingId: r.outingId, date: '2026-10-30', note: 'Pizza' });
    expect(outings.items[0].attendees.map((x: { name: string }) => x.name)).toEqual(['Anna', 'Bruno']);
    const detail = await h.call('get_person', { id: a });
    expect(detail.recentCheckIns[0].with).toEqual([{ personId: b, name: 'Bruno' }]);
    expect(detail.daysSinceLastCheckIn).toBe(3);
  });

  it('un check-in all indietro non abbassa lastCheckInAt; check_in senza data usa adesso', async () => {
    const a = await person({ firstName: 'Carla' });
    await h.call('check_in', { personIds: [a] });
    expect((await h.doc(`people/${a}`))!.lastCheckInAt).toBe(NOW);
    await h.call('check_in', { personIds: [a], date: '2026-09-01' });
    expect((await h.doc(`people/${a}`))!.lastCheckInAt).toBe(NOW);
  });

  it('update_outing toglie e aggiunge persone e ricalcola lastCheckInAt; delete_outing fa tombstone', async () => {
    const a = await person({ firstName: 'Dario' });
    const b = await person({ firstName: 'Elena' });
    const c = await person({ firstName: 'Fabio' });
    const old = await h.call('check_in', { personIds: [b], date: '2026-10-01' });
    const r = await h.call('check_in', { personIds: [a, b], date: '2026-10-30', note: 'Cena' });
    await h.call('update_outing', { outingId: r.outingId, personIds: [a, c], date: '2026-10-31', note: null });
    const rows = (await testDb().collection(`users/${h.uid}/checkIns`).get()).docs.map((d) => ({ id: d.id, ...d.data() })) as Array<Record<string, unknown>>;
    const outingRows = rows.filter((x) => x.outingId === r.outingId);
    expect(outingRows.filter((x) => x.deleted === true).map((x) => x.personId)).toEqual([b]);
    expect(outingRows.filter((x) => x.deleted === false).map((x) => x.personId).sort()).toEqual([a, c].sort());
    expect(outingRows.filter((x) => x.deleted === false).every((x) => x.note === null && x.at === Date.parse('2026-10-31T11:00:00Z'))).toBe(true);
    // Elena rimossa: torna al check-in precedente
    expect((await h.doc(`people/${b}`))!.lastCheckInAt).toBe(Date.parse('2026-10-01T10:00:00Z'));
    expect((await h.doc(`people/${c}`))!.lastCheckInAt).toBe(Date.parse('2026-10-31T11:00:00Z'));

    await h.call('delete_outing', { outingId: old.outingId });
    expect((await h.doc(`checkIns/${old.checkIns[0].id}`))!.deleted).toBe(true);
    expect((await h.doc(`people/${b}`))!.lastCheckInAt).toBeNull();
    expect((await h.call('list_outings', {})).items.map((o: { outingId: string }) => o.outingId)).toEqual([r.outingId]);
  });

  it('delete_person: tombstone su persona, check-in, promemoria e completamenti; eventi scollegati; letture senza deleted', async () => {
    const a = await person({ firstName: 'Gino' });
    const b = await person({ firstName: 'Ilaria' });
    const out = await h.call('check_in', { personIds: [a, b], date: '2026-10-20' });
    const rem = await h.call('create_reminder', { personId: a, title: 'Chiamare', targetIntervalDays: 7 });
    await h.call('mark_reminder_done', { id: rem.id });
    const ev = await h.call('create_event', { title: 'Compleanno di Gino', date: '2026-12-01', personId: a });
    const ga = (id: string, personId: string) => testDb().doc(`users/${h.uid}/gameAnswers/${id}`).set({ personId, sessionId: 's1', game: 'piu_meno', itemId: 'pm-001', category: 'c', prompt: 'p', real: null, guess: null, outcome: null, fact: null, at: NOW, updatedAt: NOW, deleted: false, updatedBy: 'android:x' });
    await ga('ga-a', a);
    await ga('ga-b', b);
    const res = await h.call('delete_person', { id: a });
    expect(res).toMatchObject({ checkInsDeleted: 1, remindersDeleted: 1, eventsUnlinked: 1, gameAnswersDeleted: 1 });
    expect((await h.doc('gameAnswers/ga-a'))!.deleted).toBe(true);
    expect((await h.doc('gameAnswers/ga-b'))!.deleted).toBe(false);
    expect(await h.doc(`people/${a}`)).toMatchObject({ deleted: true, firstName: 'Gino', updatedBy: 'mcp' });
    expect((await h.doc(`reminders/${rem.id}`))!.deleted).toBe(true);
    const completions = (await testDb().collection(`users/${h.uid}/reminderCompletions`).get()).docs;
    expect(completions.every((d) => d.data().deleted === true)).toBe(true);
    expect(await h.doc(`events/${ev.id}`)).toMatchObject({ personId: null, deleted: false });
    // Ilaria resta con il suo check-in
    expect((await h.call('list_outings', {})).items[0].attendees.map((x: { personId: string }) => x.personId)).toEqual([b]);
    expect(out.outingId).toBeTruthy();
    expect((await h.call('list_people', {})).items.map((p: { id: string }) => p.id)).toEqual([b]);
    expect(await h.callError('get_person', { id: a })).toMatch(/not found/);
    expect((await h.call('list_reminders', {})).total).toBe(0);
  });

  it('list_people: ricerca per prefisso su nome, note, tag e interessi; filtri e ordinamenti', async () => {
    await person({ firstName: 'Marco', lastName: 'Bianchi', notes: 'Conosciuto in palestra', tags: ['sport'], birthday: '1990-11-10' });
    await person({ firstName: 'Mamma', isFamily: true, birthday: '1965-11-03' });
    await person({ firstName: 'Zia Rosa', birthdayOnly: true, birthday: '1952-02-29' });
    await person({ firstName: 'Luca', interests: [{ key: 'Musica', value: 'Jazz' }], tags: ['lavoro'] });
    const q = async (args: Record<string, unknown>) => (await h.call('list_people', args)).items.map((p: { name: string }) => p.name);
    expect(await q({ query: 'pale' })).toEqual(['Marco Bianchi']);
    expect(await q({ query: 'jaz' })).toEqual(['Luca']);
    expect(await q({ query: 'marco bian' })).toEqual(['Marco Bianchi']);
    expect(await q({ query: 'arco' })).toEqual([]);
    expect(await q({ tags: ['sport', 'lavoro'] })).toEqual(['Luca', 'Marco Bianchi']);
    expect(await q({ family: 'only' })).toEqual(['Mamma']);
    expect(await q({ birthdayOnly: 'exclude', family: 'exclude' })).toEqual(['Luca', 'Marco Bianchi']);
    expect(await q({ sort: 'upcomingBirthday' })).toEqual(['Mamma', 'Marco Bianchi', 'Zia Rosa', 'Luca']);
    const tags = await h.call('list_tags', {});
    expect(tags.tags).toEqual([{ tag: 'lavoro', people: 1 }, { tag: 'sport', people: 1 }]);
  });

  it('list_overdue_people esclude famiglia, check-in disattivati e solo compleanno; soglie per persona', async () => {
    const never = await person({ firstName: 'Mai' });
    const old = await person({ firstName: 'Vecchio' });
    const recent = await person({ firstName: 'Recente' });
    const custom = await person({ firstName: 'Stretto', warningDays: 2, criticalDays: 4 });
    const fam = await person({ firstName: 'Papa', isFamily: true });
    await person({ firstName: 'Spento', checkInDisabled: true });
    await h.call('check_in', { personIds: [old, fam], date: '2026-09-01' });
    await h.call('check_in', { personIds: [recent, custom], date: '2026-10-28' });
    const r = await h.call('list_overdue_people', {});
    expect(r.items.map((p: { id: string; checkInStatus: string }) => [p.id, p.checkInStatus])).toEqual([
      [never, 'NEVER'],
      [old, 'OVERDUE'],
      [custom, 'OVERDUE'],
    ]);
    const strict = await h.call('list_overdue_people', { warningDays: 3, criticalDays: 60, includeNever: false });
    expect(strict.items.map((p: { id: string; checkInStatus: string }) => [p.id, p.checkInStatus])).toEqual([
      [old, 'OVERDUE'],
      [custom, 'OVERDUE'],
      [recent, 'DUE'],
    ]);
  });

  it('upcoming_birthdays: giorni mancanti, eta, 29 febbraio', async () => {
    await person({ firstName: 'Oggi', birthday: '2000-11-02' });
    await person({ firstName: 'Domani', birthday: '1990-11-03' });
    await person({ firstName: 'Lontano', birthday: '1990-06-01' });
    await person({ firstName: 'Bisestile', birthday: '2004-02-29' });
    const r = await h.call('upcoming_birthdays', { withinDays: 120 });
    expect(r.items.map((b: { name: string; daysUntil: number; turningAge: number }) => [b.name, b.daysUntil, b.turningAge])).toEqual([
      ['Oggi', 0, 26],
      ['Domani', 1, 36],
      ['Bisestile', 118, 23],
    ]);
    expect(r.items[2].nextOccurrence).toBe('2027-02-28');
  });

  it('promemoria: creazione con jitter, done con completamento, modifica della cadenza, preset', async () => {
    const a = await person({ firstName: 'Nonna' });
    const rem = await h.call('create_reminder', { personId: a, title: ' Telefonare ', targetIntervalDays: 14, jitterPercent: 20 });
    // random = estremo basso: 11 giorni
    expect(await h.doc(`reminders/${rem.id}`)).toMatchObject({ personId: a, title: 'Telefonare', category: 'CUSTOM', targetIntervalDays: 14, jitterPercent: 20, enabled: true, lastFiredAt: null, nextFireAt: NOW + 11 * DAY, createdAt: NOW, presetKey: null, deleted: false });
    expect(rem.window).toEqual({ minDays: 11, maxDays: 17 });
    const done = await h.call('mark_reminder_done', { id: rem.id });
    expect(done).toMatchObject({ doneOn: '2026-11-02', nextFireDate: '2026-11-13' });
    const comp = await h.doc(`reminderCompletions/${done.completionId}`);
    expect(comp).toMatchObject({ reminderId: rem.id, day: 20759, at: NOW, deleted: false });
    expect(await h.doc(`reminders/${rem.id}`)).toMatchObject({ lastFiredAt: NOW, nextFireAt: NOW + 11 * DAY });
    // titolo: niente nuova data; cadenza: nuova data dalla lastFiredAt
    expect((await h.call('update_reminder', { id: rem.id, title: 'Chiamare' })).rescheduled).toBe(false);
    expect((await h.call('update_reminder', { id: rem.id, targetIntervalDays: 30, jitterPercent: 0 })).rescheduled).toBe(true);
    expect((await h.doc(`reminders/${rem.id}`))!.nextFireAt).toBe(NOW + 30 * DAY);
    const list = await h.call('list_reminders', { withinDays: 40 });
    expect(list.items[0]).toMatchObject({ id: rem.id, timesDone: 1, lastDoneOn: '2026-11-02', daysUntilNext: 30 });
    expect((await h.call('list_reminders', { withinDays: 10 })).total).toBe(0);
    const preset = await h.call('create_reminder', { personId: a, title: 'Nipoti', presetKey: 'family_grandparents' });
    expect(await h.doc(`reminders/${preset.id}`)).toMatchObject({ category: 'FAMILY', targetIntervalDays: 30, jitterPercent: 20, presetKey: 'family_grandparents' });
    await h.call('update_reminder', { id: preset.id, enabled: false });
    expect((await h.call('list_reminders', {})).total).toBe(1);
    expect((await h.call('list_reminders', { includePaused: true })).total).toBe(2);
  });

  it('eventi: creazione con ora nel fuso, filtri, modifica e tombstone', async () => {
    const a = await person({ firstName: 'Sara' });
    const past = await h.call('create_event', { title: 'Laurea', date: '2026-07-15', category: 'Traguardo' });
    const next = await h.call('create_event', { title: 'Viaggio', date: '2026-12-20', time: '08:30', personId: a });
    expect(await h.doc(`events/${next.id}`)).toMatchObject({ title: 'Viaggio', at: Date.parse('2026-12-20T07:30:00Z'), description: null, category: null, personId: a, deleted: false });
    const up = await h.call('list_events', { when: 'upcoming' });
    expect(up.items.map((e: { title: string; daysFromToday: number }) => [e.title, e.daysFromToday])).toEqual([['Viaggio', 48]]);
    expect((await h.call('list_events', { when: 'past' })).items[0]).toMatchObject({ title: 'Laurea', date: '2026-07-15', category: 'Traguardo' });
    await h.call('update_event', { id: next.id, date: '2026-12-21', personId: null });
    expect(await h.doc(`events/${next.id}`)).toMatchObject({ at: Date.parse('2026-12-21T07:30:00Z'), personId: null });
    await h.call('delete_event', { id: past.id });
    expect((await h.doc(`events/${past.id}`))!.deleted).toBe(true);
    expect((await h.call('list_events', {})).total).toBe(1);
  });

  it('impostazioni: default, aggiornamento con coerce e fuso usato per le date', async () => {
    expect(await h.call('get_settings', {})).toMatchObject({ warningDays: 14, criticalDays: 30, birthdayOffsets: [0, 1, 7], dailyReminderHour: 5, timeZone: 'Europe/Rome' });
    const r = await h.call('update_settings', { warningDays: 20, criticalDays: 10, birthdayOffsets: [7, 0, 30], timeZone: 'America/New_York' });
    expect(r.settings).toMatchObject({ warningDays: 20, criticalDays: 21, birthdayOffsets: [0, 7, 30], timeZone: 'America/New_York' });
    expect(await h.doc('settings/main')).toMatchObject({ warningDays: 20, criticalDays: 21, updatedBy: 'mcp', deleted: false });
    expect(await h.callError('update_settings', { birthdayOffsets: [2] })).toMatch(/allowed/);
    expect(await h.callError('update_settings', { timeZone: 'Mars/Base' })).toMatch(/Unknown time zone/);
    expect((await h.call('get_profile', {})).timeZone).toBe('America/New_York');
  });

  it('confini: raw_read solo sotto il proprio uid, id e percorsi validati', async () => {
    await testDb().doc('users/altro-utente/people/x').set({ firstName: 'Segreto', deleted: false });
    expect(await h.callError('raw_read', { path: 'users/altro-utente/people' })).toMatch(/relativ/);
    expect(await h.callError('raw_read', { path: '../altro-utente/people' })).toMatch(/non ammessi/);
    expect(await h.callError('get_person', { id: '../x' })).toMatch(/invalid id/);
    const a = await person({ firstName: 'Tina' });
    const r = await h.call('raw_read', { path: 'people' });
    expect(r.documents.map((d: { id: string }) => d.id)).toEqual([a]);
    expect((await h.call('raw_read', { path: `people/${a}` })).data.serverUpdatedAt).toMatch(/^\d{4}-/);
    // il client confinato rifiuta qualunque percorso fuori da users/{uid}
    await expect(h.db.doc('users/altro-utente/people/x').get()).rejects.toThrow(/non consentito/);
  });

  it('validazioni: persona inesistente, data impossibile, soglie incomplete', async () => {
    expect(await h.callError('check_in', { personIds: ['nope'] })).toMatch(/not found/);
    expect(await h.callError('create_person', { firstName: 'X', birthday: '2026-02-30' })).toMatch(/birthday/);
    expect(await h.callError('create_person', { firstName: 'X', warningDays: 3 })).toMatch(/both/);
    expect(await h.callError('create_person', { firstName: '   ' })).toMatch(/required/);
  });

  it('storico dei promemoria: aggiunta nel passato, lista, modifica, cancellazione e ripianificazione come l app', async () => {
    const a = await person({ firstName: 'Zio' });
    const rem = await h.call('create_reminder', { personId: a, title: 'Chiamare', targetIntervalDays: 14, jitterPercent: 0 });
    const r = () => h.doc(`reminders/${rem.id}`);
    // ultima notifica del telefono: le modifiche allo storico non la toccano (solo lo svuotamento la azzera)
    const LF = Date.parse('2026-10-28T08:00:00Z');
    await h.call('update_reminder', { id: rem.id, lastFiredAt: '2026-10-28T08:00:00Z' });

    const first = await h.call('add_reminder_completion', { reminderId: rem.id, date: '2026-10-20', time: '18:30', note: ' cena ' });
    const t1 = Date.parse('2026-10-20T16:30:00Z'); // 18:30 a Roma (CEST)
    expect(await h.doc(`reminderCompletions/${first.completionId}`)).toMatchObject({ reminderId: rem.id, day: 20746, at: t1, note: 'cena', deleted: false, updatedBy: 'mcp' });
    expect(first.schedule).toMatchObject({ rescheduled: true, timesDone: 1, lastDoneOn: '2026-10-20' });
    expect(await r()).toMatchObject({ lastFiredAt: LF, nextFireAt: t1 + 14 * DAY });

    // piu vecchio dell'ultimo: solo storico; senza ora resta solo il giorno
    const old = await h.call('add_reminder_completion', { reminderId: rem.id, date: '2026-10-10' });
    expect(old.schedule.rescheduled).toBe(false);
    expect(await h.doc(`reminderCompletions/${old.completionId}`)).toMatchObject({ day: 20736, at: null });
    expect((await h.doc(`reminderCompletions/${old.completionId}`))!.note).toBeUndefined();

    const list = await h.call('list_reminder_completions', { reminderId: rem.id });
    expect(list.items.map((c: { id: string; date: string; at: string | null; note: string | null }) => [c.id, c.date, c.at, c.note])).toEqual([
      [first.completionId, '2026-10-20', '2026-10-20T18:30:00+02:00', 'cena'],
      [old.completionId, '2026-10-10', null, null],
    ]);
    expect(list.items[0]).toMatchObject({ reminderTitle: 'Chiamare', personId: a, personName: 'Zio' });
    expect((await h.call('list_reminder_completions', { from: '2026-10-15' })).total).toBe(1);
    expect((await h.call('list_reminder_completions', { personId: a })).total).toBe(2);
    expect((await h.call('list_reminders', { includePaused: true })).items[0]).toMatchObject({ timesDone: 2, lastDoneOn: '2026-10-20' });

    // la data cambia e l'ora resta (dopo il cambio d'ora: CET); la cadenza era ancorata qui e la segue
    const t2 = Date.parse('2026-10-25T17:30:00Z');
    const upd = await h.call('update_reminder_completion', { id: first.completionId, date: '2026-10-25', note: null });
    expect(upd.schedules[0]).toMatchObject({ rescheduled: true, lastDoneOn: '2026-10-25' });
    expect(await h.doc(`reminderCompletions/${first.completionId}`)).toMatchObject({ day: 20751, at: t2, note: null });
    expect(await r()).toMatchObject({ lastFiredAt: LF, nextFireAt: t2 + 14 * DAY });

    // via l'ultimo: si riparte dal precedente (solo giorno = mezzogiorno locale)
    const tOld = Date.parse('2026-10-10T10:00:00Z');
    expect((await h.call('delete_reminder_completion', { id: first.completionId })).schedule).toMatchObject({ rescheduled: true, lastDoneOn: '2026-10-10' });
    expect((await h.doc(`reminderCompletions/${first.completionId}`))!.deleted).toBe(true);
    expect(await r()).toMatchObject({ lastFiredAt: LF, nextFireAt: tOld + 14 * DAY });
    // storico vuoto: mai scattato, prossima data da adesso
    await h.call('delete_reminder_completion', { id: old.completionId });
    expect(await r()).toMatchObject({ lastFiredAt: null, nextFireAt: NOW + 14 * DAY });
    expect((await h.call('list_reminder_completions', {})).total).toBe(0);

    // niente futuro; reschedule false lascia stare la cadenza
    expect(await h.callError('add_reminder_completion', { reminderId: rem.id, date: '2026-11-03' })).toMatch(/future/);
    expect(await h.callError('add_reminder_completion', { reminderId: rem.id, time: '23:00' })).toMatch(/future/);
    expect(await h.callError('add_reminder_completion', { reminderId: rem.id, at: '2026-11-01T09:00:00+01:00', date: '2026-11-01' })).toMatch(/either/);
    await h.call('add_reminder_completion', { reminderId: rem.id, at: '2026-11-01T09:00:00+01:00', reschedule: false });
    expect(await r()).toMatchObject({ lastFiredAt: null, nextFireAt: NOW + 14 * DAY });

    // spostare un completamento su un altro promemoria ricalcola entrambi
    const other = await h.call('create_reminder', { personId: a, title: 'Regalo', targetIntervalDays: 30, jitterPercent: 0 });
    const moved = (await h.call('list_reminder_completions', { reminderId: rem.id })).items[0].id;
    const mv = await h.call('update_reminder_completion', { id: moved, reminderId: other.id });
    expect(mv.schedules.map((s: { reminderId: string }) => s.reminderId)).toEqual([rem.id, other.id]);
    expect(await h.doc(`reminders/${other.id}`)).toMatchObject({ lastFiredAt: null, nextFireAt: Date.parse('2026-11-01T08:00:00Z') + 30 * DAY });
    // il promemoria di partenza resta senza storico: lastFiredAt null e data da adesso
    expect(await r()).toMatchObject({ lastFiredAt: null, nextFireAt: NOW + 14 * DAY });

    const done = await h.call('mark_reminder_done', { id: rem.id, note: 'fatto' });
    expect(await h.doc(`reminderCompletions/${done.completionId}`)).toMatchObject({ at: NOW, note: 'fatto' });
  });

  it('update_reminder imposta ogni campo: persona, preset, ultime date, prossima data esplicita o riestratta', async () => {
    const a = await person({ firstName: 'Ada' });
    const b = await person({ firstName: 'Bea' });
    const rem = await h.call('create_reminder', { personId: a, title: 'Scrivere', targetIntervalDays: 14, jitterPercent: 0 });
    await h.call('update_reminder', { id: rem.id, personId: b, presetKey: 'friend_face_time', lastFiredAt: '2026-10-01T10:00:00+02:00', createdAt: '2026-09-01T00:00:00Z' });
    expect(await h.doc(`reminders/${rem.id}`)).toMatchObject({ personId: b, presetKey: 'friend_face_time', lastFiredAt: Date.parse('2026-10-01T08:00:00Z'), createdAt: Date.parse('2026-09-01T00:00:00Z'), nextFireAt: NOW + 14 * DAY });
    const byDate = await h.call('update_reminder', { id: rem.id, nextFireDate: '2026-12-24', nextFireTime: '09:15' });
    expect(byDate).toMatchObject({ rescheduled: true, nextFireDate: '2026-12-24', nextFireAt: '2026-12-24T09:15:00+01:00' });
    await h.call('update_reminder', { id: rem.id, nextFireDate: '2026-12-25' });
    expect((await h.doc(`reminders/${rem.id}`))!.nextFireAt).toBe(Date.parse('2026-12-25T08:15:00Z'));
    await h.call('update_reminder', { id: rem.id, nextFireAt: '2026-11-20T07:00:00Z' });
    expect((await h.doc(`reminders/${rem.id}`))!.nextFireAt).toBe(Date.parse('2026-11-20T07:00:00Z'));
    await h.call('update_reminder', { id: rem.id, redraw: 'fromLastFired' });
    expect((await h.doc(`reminders/${rem.id}`))!.nextFireAt).toBe(Date.parse('2026-10-01T08:00:00Z') + 14 * DAY);
    await h.call('update_reminder', { id: rem.id, redraw: 'fromNow', presetKey: null, lastFiredAt: null });
    expect(await h.doc(`reminders/${rem.id}`)).toMatchObject({ nextFireAt: NOW + 14 * DAY, presetKey: null, lastFiredAt: null });
    expect(await h.callError('update_reminder', { id: rem.id, presetKey: 'nope' })).toMatch(/Unknown presetKey/);
    expect(await h.callError('update_reminder', { id: rem.id, nextFireAt: '2026-11-20T07:00:00Z', redraw: 'fromNow' })).toMatch(/not both/);
    expect(await h.callError('update_reminder', { id: rem.id, nextFireTime: '10:00' })).toMatch(/nextFireDate/);
    expect(await h.callError('update_reminder', { id: rem.id, lastFiredAt: '2026-10-01T10:00' })).toMatch(/offset/);
    expect(await h.callError('update_reminder', { id: rem.id, personId: 'nope' })).toMatch(/not found/);
  });

  it('check-in: piu giorni, istante esatto, lista, modifica di una riga (stacca dall uscita), cancellazione', async () => {
    const a = await person({ firstName: 'Aldo' });
    const b = await person({ firstName: 'Bice' });
    const c = await person({ firstName: 'Ciro' });
    const multi = await h.call('check_in', { personIds: [a, b], dates: ['2026-10-02', '2026-10-01'], note: 'Gita' });
    expect(multi.outings.map((o: { date: string }) => o.date)).toEqual(['2026-10-01', '2026-10-02']);
    expect(new Set(multi.outings.map((o: { outingId: string }) => o.outingId)).size).toBe(2);
    const exact = await h.call('check_in', { personIds: [a], at: '2026-10-05T20:00:00+02:00' });
    expect((await h.doc(`checkIns/${exact.checkIns[0].id}`))!.at).toBe(Date.parse('2026-10-05T18:00:00Z'));
    expect(await h.callError('check_in', { personIds: [a], at: '2026-10-05T20:00:00+02:00', date: '2026-10-05' })).toMatch(/either/);

    const hist = await h.call('list_check_ins', { personId: a });
    expect(hist.items.map((x: { date: string }) => x.date)).toEqual(['2026-10-05', '2026-10-02', '2026-10-01']);
    expect(hist.items[1]).toMatchObject({ personName: 'Aldo', note: 'Gita', with: [{ personId: b, name: 'Bice' }] });
    expect((await h.call('list_check_ins', { from: '2026-10-02', to: '2026-10-02' })).total).toBe(2);

    // riga di Aldo nell'uscita condivisa del 2/10: si stacca, Bice resta com'era
    const day2 = multi.outings[1];
    const aldoRow = day2.checkIns.find((x: { personId: string }) => x.personId === a).id;
    const bice2 = day2.checkIns.find((x: { personId: string }) => x.personId === b).id;
    const upd = await h.call('update_check_in', { checkInId: aldoRow, note: 'solo io', time: '19:00' });
    expect(upd.detached).toBe(true);
    const aldoDoc = (await h.doc(`checkIns/${aldoRow}`))!;
    expect(aldoDoc).toMatchObject({ note: 'solo io', at: Date.parse('2026-10-02T17:00:00Z') });
    expect(aldoDoc.outingId).not.toBe(day2.outingId);
    expect(await h.doc(`checkIns/${bice2}`)).toMatchObject({ note: 'Gita', outingId: day2.outingId });

    // keepOuting: resta nell'uscita del 1/10
    const day1 = multi.outings[0];
    const aldo1 = day1.checkIns.find((x: { personId: string }) => x.personId === a).id;
    expect((await h.call('update_check_in', { checkInId: aldo1, time: '21:00', keepOuting: true })).detached).toBe(false);
    expect((await h.doc(`checkIns/${aldo1}`))!.outingId).toBe(day1.outingId);

    // riassegnata a Ciro: last-seen di entrambi ricalcolato
    await h.call('update_check_in', { checkInId: exact.checkIns[0].id, personId: c });
    expect((await h.doc(`people/${c}`))!.lastCheckInAt).toBe(Date.parse('2026-10-05T18:00:00Z'));
    expect((await h.doc(`people/${a}`))!.lastCheckInAt).toBe(Date.parse('2026-10-02T17:00:00Z'));

    await h.call('delete_check_in', { checkInId: aldoRow });
    expect((await h.doc(`checkIns/${aldoRow}`))!.deleted).toBe(true);
    expect((await h.doc(`people/${a}`))!.lastCheckInAt).toBe(Date.parse('2026-10-01T19:00:00Z'));
    expect(await h.callError('update_check_in', { checkInId: aldoRow, note: 'x' })).toMatch(/not found/);
    expect(await h.callError('update_check_in', { checkInId: aldo1 })).toMatch(/Nothing to update/);

    // date senza time tiene l'ora locale della riga (20:00), anche oltre il cambio d'ora
    await h.call('update_check_in', { checkInId: exact.checkIns[0].id, date: '2026-10-26' });
    expect((await h.doc(`checkIns/${exact.checkIns[0].id}`))!.at).toBe(Date.parse('2026-10-26T19:00:00Z'));
    await h.call('update_check_in', { checkInId: exact.checkIns[0].id, date: '2026-10-27', time: '08:00' });
    expect((await h.doc(`checkIns/${exact.checkIns[0].id}`))!.at).toBe(Date.parse('2026-10-27T07:00:00Z'));
  });

  it('uscite con fine: endTime oltre mezzanotte, endAt in lista, durata tenuta negli spostamenti, null la toglie', async () => {
    const a = await person({ firstName: 'Elsa' });
    const b = await person({ firstName: 'Fabio' });
    // 18:00 -> 07:30 del giorno dopo (Roma, CET)
    const night = await h.call('check_in', { personIds: [a, b], date: '2026-10-30', time: '18:00', endTime: '07:30', note: 'Festa' });
    const start = Date.parse('2026-10-30T17:00:00Z');
    const end = Date.parse('2026-10-31T06:30:00Z');
    expect(night).toMatchObject({ at: '2026-10-30T18:00:00+01:00', endAt: '2026-10-31T07:30:00+01:00' });
    for (const c of night.checkIns) expect(await h.doc(`checkIns/${c.id}`)).toMatchObject({ at: start, endAt: end });
    const listed = (await h.call('list_outings', {})).items.find((o: { outingId: string }) => o.outingId === night.outingId);
    expect(listed).toMatchObject({ at: '2026-10-30T18:00:00+01:00', endAt: '2026-10-31T07:30:00+01:00' });
    expect((await h.call('list_check_ins', { outingId: night.outingId })).items[0].endAt).toBe('2026-10-31T07:30:00+01:00');

    // senza fine: endAt null in scrittura e in lettura; un documento vecchio senza il campo resta senza fine
    const plain = await h.call('check_in', { personIds: [a], date: '2026-10-20' });
    expect((await h.doc(`checkIns/${plain.checkIns[0].id}`))!.endAt).toBeNull();
    expect((await h.call('list_outings', { from: '2026-10-20', to: '2026-10-20' })).items[0].endAt).toBeNull();
    await testDb().doc(`users/${h.uid}/checkIns/legacy-1`).set({ personId: a, at: Date.parse('2026-10-10T10:00:00Z'), note: null, outingId: 'legacy-o', updatedAt: NOW, deleted: false, updatedBy: 'android:x' });
    const fresh = await makeHarness({ uid: h.uid }); // letture memorizzate per contesto: un contesto nuovo vede il documento
    opened.push(fresh);
    expect((await fresh.call('list_outings', { from: '2026-10-10', to: '2026-10-10' })).items[0]).toMatchObject({ outingId: 'legacy-o', endAt: null });

    // validazione
    expect(await h.callError('check_in', { personIds: [a], at: '2026-10-05T20:00:00+02:00', endAt: '2026-10-05T19:00:00+02:00' })).toMatch(/after the start/);
    expect(await h.callError('check_in', { personIds: [a], date: '2026-10-05', endAt: '2026-10-05T19:00:00+02:00', endTime: '19:00' })).toMatch(/either endAt or endTime/);
    expect(await h.callError('check_in', { personIds: [a], dates: ['2026-10-05', '2026-10-06'], endAt: '2026-10-05T19:00:00+02:00' })).toMatch(/endTime/);
    const days = await h.call('check_in', { personIds: [a], dates: ['2026-10-05', '2026-10-06'], time: '09:00', endTime: '11:30' });
    expect(days.outings.map((o: { endAt: string }) => o.endAt)).toEqual(['2026-10-05T11:30:00+02:00', '2026-10-06T11:30:00+02:00']);

    // update_outing: spostare l'inizio tiene la durata (13h30), una fine nuova la sostituisce, null la toglie
    const moved = await h.call('update_outing', { outingId: night.outingId, date: '2026-11-06', time: '20:00' });
    expect(moved).toMatchObject({ at: '2026-11-06T20:00:00+01:00', endAt: '2026-11-07T09:30:00+01:00' });
    for (const c of night.checkIns) expect((await h.doc(`checkIns/${c.id}`))!.endAt).toBe(Date.parse('2026-11-07T08:30:00Z'));
    expect((await h.call('update_outing', { outingId: night.outingId, endTime: '23:00' })).endAt).toBe('2026-11-06T23:00:00+01:00');
    expect(await h.callError('update_outing', { outingId: night.outingId, endAt: '2026-11-06T19:00:00+01:00' })).toMatch(/after the start/);
    const added = await h.call('update_outing', { outingId: night.outingId, addPersonIds: [await person({ firstName: 'Gino' })] });
    expect(added.endAt).toBe('2026-11-06T23:00:00+01:00');
    const rows = (await h.call('list_check_ins', { outingId: night.outingId })).items;
    expect(rows.map((r: { endAt: string }) => r.endAt)).toEqual(['2026-11-06T23:00:00+01:00', '2026-11-06T23:00:00+01:00', '2026-11-06T23:00:00+01:00']);
    expect((await h.call('update_outing', { outingId: night.outingId, endAt: null })).endAt).toBeNull();
    for (const c of night.checkIns) expect((await h.doc(`checkIns/${c.id}`))!.endAt).toBeNull();

    // update_check_in: endTime da solo, poi lo spostamento dell'ora tiene la durata (staccata dall'uscita)
    const solo = await h.call('update_check_in', { checkInId: night.checkIns[0].id, endTime: '22:15' });
    expect(solo).toMatchObject({ detached: true, checkIn: { at: '2026-11-06T20:00:00+01:00', endAt: '2026-11-06T22:15:00+01:00' } });
    const later = await h.call('update_check_in', { checkInId: night.checkIns[0].id, time: '21:00' });
    expect(later.checkIn.endAt).toBe('2026-11-06T23:15:00+01:00');
    expect(await h.callError('update_check_in', { checkInId: night.checkIns[0].id, endAt: '2026-11-06T20:00:00+01:00' })).toMatch(/after the start/);
    expect((await h.call('update_check_in', { checkInId: night.checkIns[0].id, endTime: null })).checkIn.endAt).toBeNull();
  });

  it('check_in con endDate: un periodo continuo diventa un uscita per giorno con la sua fetta reale', async () => {
    const a = await person({ firstName: 'Ida' });
    const b = await person({ firstName: 'Leo' });
    const trip = await h.call('check_in', { personIds: [a, b], date: '2026-11-28', time: '13:30', endDate: '2026-12-01', endTime: '01:30', note: 'Viaggio' });
    expect(trip.outings.map((o: { date: string; at: string; endAt: string }) => [o.date, o.at, o.endAt])).toEqual([
      ['2026-11-28', '2026-11-28T13:30:00+01:00', '2026-11-29T00:00:00+01:00'],
      ['2026-11-29', '2026-11-29T00:00:00+01:00', '2026-11-30T00:00:00+01:00'],
      ['2026-11-30', '2026-11-30T00:00:00+01:00', '2026-12-01T00:00:00+01:00'],
      ['2026-12-01', '2026-12-01T00:00:00+01:00', '2026-12-01T01:30:00+01:00'],
    ]);
    // un outingId per giorno, condiviso dai presenti; ogni riga ha la sua fetta e la nota comune
    const ids = trip.outings.map((o: { outingId: string }) => o.outingId);
    expect(new Set(ids).size).toBe(4);
    for (const o of trip.outings) {
      expect(o.checkIns.map((c: { personId: string }) => c.personId).sort()).toEqual([a, b].sort());
      for (const c of o.checkIns) expect(await h.doc(`checkIns/${c.id}`)).toMatchObject({ outingId: o.outingId, at: Date.parse(o.at), endAt: Date.parse(o.endAt), note: 'Viaggio' });
    }
    expect((await h.doc(`people/${a}`))!.lastCheckInAt).toBe(Date.parse('2026-12-01T00:00:00+01:00'));

    // senza time parte a 00:00, senza endTime finisce alla fine di endDate; fine a mezzanotte = ultimo giorno scartato
    const whole = await h.call('check_in', { personIds: [a], date: '2026-10-10', endDate: '2026-10-11' });
    expect(whole.outings.map((o: { at: string; endAt: string }) => [o.at, o.endAt])).toEqual([
      ['2026-10-10T00:00:00+02:00', '2026-10-11T00:00:00+02:00'],
      ['2026-10-11T00:00:00+02:00', '2026-10-12T00:00:00+02:00'],
    ]);
    const midnight = await h.call('check_in', { personIds: [a], date: '2026-10-14', time: '20:00', endDate: '2026-10-15', endTime: '00:00' });
    expect(midnight).toMatchObject({ date: '2026-10-14', at: '2026-10-14T20:00:00+02:00', endAt: '2026-10-15T00:00:00+02:00' });
    expect(midnight.outings).toBeUndefined();

    // endDate uguale a date = uscita di un giorno come prima (mezzogiorno, endTime prima dell'inizio = giorno dopo)
    expect(await h.call('check_in', { personIds: [a], date: '2026-10-16', endDate: '2026-10-16' })).toMatchObject({ at: '2026-10-16T12:00:00+02:00', endAt: null });
    expect(await h.call('check_in', { personIds: [a], date: '2026-10-17', time: '18:00', endDate: '2026-10-17', endTime: '07:30' })).toMatchObject({ endAt: '2026-10-18T07:30:00+02:00' });

    // validazione
    expect(await h.callError('check_in', { personIds: [a], date: '2026-10-20', endDate: '2026-10-19' })).toMatch(/must not be before/);
    expect(await h.callError('check_in', { personIds: [a], dates: ['2026-10-20'], endDate: '2026-10-21' })).toMatch(/not combinable/);
    expect(await h.callError('check_in', { personIds: [a], at: '2026-10-20T10:00:00+02:00', endDate: '2026-10-21' })).toMatch(/not combinable/);
    expect(await h.callError('check_in', { personIds: [a], date: '2026-10-20', endAt: '2026-10-21T10:00:00+02:00', endDate: '2026-10-21' })).toMatch(/not combinable/);
    expect(await h.callError('check_in', { personIds: [a], endDate: '2026-10-21' })).toMatch(/needs date/);
    expect(await h.callError('check_in', { personIds: [a], date: '2026-10-20', endDate: '2026-10-21', endTime: null })).toMatch(/cannot be null/);
  });

  it('update_outing aggiunge e toglie persone senza riscrivere la lista intera', async () => {
    const a = await person({ firstName: 'Ugo' });
    const b = await person({ firstName: 'Vera' });
    const c = await person({ firstName: 'Walter' });
    const o = await h.call('check_in', { personIds: [a, b], date: '2026-10-30' });
    const r = await h.call('update_outing', { outingId: o.outingId, addPersonIds: [c], removePersonIds: [a], at: '2026-10-30T21:00:00+01:00' });
    expect(r).toMatchObject({ attendees: 2, added: 1, removedCheckIns: 1 });
    const out = (await h.call('list_outings', {})).items[0];
    expect(out.attendees.map((x: { personId: string }) => x.personId).sort()).toEqual([b, c].sort());
    expect(out.at).toBe('2026-10-30T21:00:00+01:00');
    // date senza time tiene le 21:00 dell'uscita (prima era mezzogiorno)
    await h.call('update_outing', { outingId: o.outingId, date: '2026-10-29' });
    expect((await h.call('list_outings', {})).items[0].at).toBe('2026-10-29T21:00:00+01:00');
    await h.call('update_outing', { outingId: o.outingId, time: '09:30' });
    expect((await h.call('list_outings', {})).items[0].at).toBe('2026-10-29T09:30:00+01:00');
    expect((await h.doc(`people/${a}`))!.lastCheckInAt).toBeNull();
    expect(await h.callError('update_outing', { outingId: o.outingId, removePersonIds: [b, c] })).toMatch(/delete_outing/);
    expect(await h.callError('update_outing', { outingId: o.outingId, removePersonIds: [a] })).toMatch(/Not in this outing/);
    expect(await h.callError('update_outing', { outingId: o.outingId, personIds: [a], addPersonIds: [b] })).toMatch(/not both/);
  });

  it('update_person: tag e interessi incrementali, una sola soglia su soglie gia personali', async () => {
    const a = await person({ firstName: 'Eva', tags: ['amici', 'calcio'], interests: [{ key: 'Cibo', value: 'Sushi' }, { key: 'Film', value: 'Noir' }], warningDays: 5, criticalDays: 10 });
    await h.call('update_person', { id: a, addTags: [' lavoro', 'amici'], removeTags: ['calcio'], addInterests: [{ key: 'cibo', value: 'Ramen' }], removeInterestKeys: ['FILM'], criticalDays: 20 });
    expect(await h.doc(`people/${a}`)).toMatchObject({ tags: ['amici', 'lavoro'], interests: [{ key: 'cibo', value: 'Ramen' }], warningDays: 5, criticalDays: 20 });
    expect(await h.callError('update_person', { id: a, tags: ['x'], addTags: ['y'] })).toMatch(/not both/);
    const b = await person({ firstName: 'Fede' });
    expect(await h.callError('update_person', { id: b, warningDays: 3 })).toMatch(/both/);
  });

  it('raw_write: merge, create, set, tombstone e valori speciali, sempre con i campi di sync e solo sotto il proprio uid', async () => {
    const a = await person({ firstName: 'Gaia', notes: 'x' });
    expect(await h.call('raw_write', { op: 'merge', path: `people/${a}`, data: { notes: 'scritto a mano', extra: { deep: 1 } } })).toMatchObject({ ok: true, deleted: false });
    const doc = (await h.doc(`people/${a}`))!;
    expect(doc).toMatchObject({ firstName: 'Gaia', notes: 'scritto a mano', extra: { deep: 1 }, updatedBy: 'mcp', deleted: false, updatedAt: NOW });
    expect(doc.serverUpdatedAt).toBeInstanceOf(Timestamp);
    await h.call('raw_write', { op: 'merge', path: `people/${a}`, data: { extra: { $delete: true }, when: { $timestamp: '2026-10-01T00:00:00Z' } } });
    const after = (await h.doc(`people/${a}`))!;
    expect(after.extra).toBeUndefined();
    expect(after.when).toBeInstanceOf(Timestamp);

    await h.call('raw_write', { op: 'create', path: 'events/ev-1', data: { title: 'Grezzo', at: NOW } });
    expect((await h.call('list_events', {})).items.map((e: { id: string }) => e.id)).toEqual(['ev-1']);
    expect(await h.callError('raw_write', { op: 'create', path: 'events/ev-1', data: { title: 'Doppio' } })).toMatch(/Error/);
    await h.call('raw_write', { op: 'set', path: 'events/ev-1', data: { title: 'Sostituito', at: NOW } });
    expect(await h.doc('events/ev-1')).toMatchObject({ title: 'Sostituito', deleted: false, updatedBy: 'mcp' });

    expect(await h.call('raw_write', { op: 'delete', path: 'events/ev-1' })).toMatchObject({ tombstone: true });
    expect(await h.doc('events/ev-1')).toMatchObject({ title: 'Sostituito', deleted: true });
    expect((await h.call('list_events', {})).total).toBe(0);
    // su un tombstone niente resurrezioni silenziose: merge e set senza deleted esplicito sono rifiutati
    expect(await h.callError('raw_write', { op: 'merge', path: 'events/ev-1', data: { title: 'Rivive?' } })).toMatch(/tombstone/);
    expect(await h.callError('raw_write', { op: 'set', path: 'events/ev-1', data: { title: 'Rivive?', at: NOW } })).toMatch(/tombstone/);
    expect(await h.doc('events/ev-1')).toMatchObject({ title: 'Sostituito', deleted: true });
    // deleted: true esplicito modifica il tombstone senza farlo rivivere
    await h.call('raw_write', { op: 'merge', path: 'events/ev-1', data: { title: 'Ancora cancellato', deleted: true } });
    expect(await h.doc('events/ev-1')).toMatchObject({ title: 'Ancora cancellato', deleted: true });
    expect((await h.call('list_events', {})).total).toBe(0);
    // ripristino voluto
    await h.call('raw_write', { op: 'merge', path: 'events/ev-1', data: { deleted: false } });
    expect((await h.call('list_events', {})).total).toBe(1);

    expect(await h.callError('raw_write', { op: 'delete', path: 'events/nope' })).toMatch(/not found/);
    expect(await h.callError('raw_write', { op: 'set', path: 'events/ev-1', data: { title: { $delete: true } } })).toMatch(/merge/);
    expect(await h.callError('raw_write', { op: 'merge', path: 'events/ev-1', data: { updatedBy: 'android:x' } })).toMatch(/Sync fields/);
    expect(await h.callError('raw_write', { op: 'merge', path: 'events', data: { a: 1 } })).toMatch(/document/);
    expect(await h.callError('raw_write', { op: 'merge', path: 'users/altro-utente/people/x', data: { a: 1 } })).toMatch(/relativ/);
    expect(await h.callError('raw_write', { op: 'merge', path: 'people/../../altro-utente/people/x', data: { a: 1 } })).toMatch(/non ammessi/);
    expect(await h.callError('raw_write', { op: 'merge', path: '/people/x', data: { a: 1 } })).toMatch(/relativ/);
    expect(await h.callError('raw_write', { op: 'merge', path: 'people/x', data: {} })).toMatch(/data is required/);
  });

  it('gender e spicyEnabled: create/update/get, null cancella, valori non validi respinti', async () => {
    // scritto prima di ogni lettura, perche il contesto tiene in memoria le collezioni lette
    await testDb().doc(`users/${h.uid}/people/old`).set({ firstName: 'Vecchio', updatedAt: NOW, deleted: false, updatedBy: 'android:x' });
    const id = await person({ firstName: 'Lia', gender: 'female', spicyEnabled: true });
    expect(await h.doc(`people/${id}`)).toMatchObject({ gender: 'female', spicyEnabled: true });
    expect(await h.call('get_person', { id })).toMatchObject({ gender: 'female', spicyEnabled: true });
    await h.call('update_person', { id, gender: null, spicyEnabled: false });
    expect(await h.doc(`people/${id}`)).toMatchObject({ gender: null, spicyEnabled: false });
    expect((await h.call('list_people', {})).items.find((p: { id: string }) => p.id === id)).toMatchObject({ gender: null, spicyEnabled: false });
    expect(await h.callError('update_person', { id, gender: 'x' })).toBeTruthy();
    // documento legacy senza i campi: lettura tollerante
    expect(await h.call('get_person', { id: 'old' })).toMatchObject({ gender: null, spicyEnabled: false });
  });

  it('list_game_answers: filtri, ordine per at decrescente, ISO con offset, tombstone esclusi', async () => {
    const a = await person({ firstName: 'Anna' });
    const b = await person({ firstName: 'Bruno' });
    const put = (id: string, personId: string, game: string, at: number, extra: Record<string, unknown> = {}) =>
      testDb().doc(`users/${h.uid}/gameAnswers/${id}`).set({ personId, sessionId: 's1', game, itemId: 'pm-042', category: 'cibo', prompt: 'Quanto?', real: '3', guess: '4', outcome: 'close', fact: null, at, updatedAt: NOW, deleted: false, updatedBy: 'android:x', ...extra });
    await put('g1', a, 'piu_meno', Date.parse('2026-10-01T10:00:00Z'));
    await put('g2', a, 'regali', Date.parse('2026-10-03T10:00:00Z'), { real: null, guess: null, outcome: null });
    await put('g3', b, 'piu_meno', Date.parse('2026-10-02T10:00:00Z'));
    await put('g4', a, 'piu_meno', Date.parse('2026-10-04T10:00:00Z'), { deleted: true });
    const all = await h.call('list_game_answers', {});
    expect(all.items.map((x: { id: string }) => x.id)).toEqual(['g2', 'g3', 'g1']);
    expect(all.items[0]).toMatchObject({ personName: 'Anna', game: 'regali', at: '2026-10-03T12:00:00+02:00', real: null, outcome: null });
    expect(all.items[2]).toMatchObject({ itemId: 'pm-042', category: 'cibo', prompt: 'Quanto?', real: '3', guess: '4', outcome: 'close', sessionId: 's1' });
    expect((await h.call('list_game_answers', { personId: a })).items.map((x: { id: string }) => x.id)).toEqual(['g2', 'g1']);
    expect((await h.call('list_game_answers', { game: 'piu_meno' })).items.map((x: { id: string }) => x.id)).toEqual(['g3', 'g1']);
    expect((await h.call('list_game_answers', { limit: 1 })).items).toHaveLength(1);
    expect(await h.callError('list_game_answers', { game: 'poker' })).toBeTruthy();
  });
});
