/**
 * Uscite su piu giorni, stessa regola dell'app: un periodo continuo da inizio a fine si salva come un'uscita per
 * giorno (outingId suo per ogni giorno, condiviso dai presenti), ognuna con la sua fetta reale nel fuso
 * dell'utente: il primo giorno dall'ora di inizio alla mezzanotte dopo, i giorni in mezzo da 00:00 a 00:00 del
 * giorno dopo, l'ultimo da 00:00 all'ora di fine. Se la fine cade esattamente a mezzanotte l'ultima fetta e' vuota
 * e si scarta. Le mezzanotti si calcolano nel fuso, quindi i giorni del cambio d'ora durano 23 o 25 ore.
 */
import { addDays, formatInstant, localDateOf, zonedEpoch, type LocalDate } from './dates.js';
import { ToolError } from './errors.js';

export interface DaySlice {
  /** Giorno locale della fetta. */
  day: LocalDate;
  /** Inizio della fetta (epoch millis): l'inizio del periodo il primo giorno, la mezzanotte locale gli altri. */
  startMs: number;
  /** Fine della fetta (epoch millis): la mezzanotte locale dopo, o la fine del periodo l'ultimo giorno. */
  endMs: number;
}

/** Mezzanotte locale che apre il giorno dopo `day` nel fuso. */
export function nextMidnight(day: LocalDate, tz: string): number {
  return zonedEpoch(addDays(day, 1), 0, 0, tz);
}

/**
 * Divide il periodo [startMs, endMs) in fette per giorno locale nel fuso `tz`. La fine deve essere dopo l'inizio,
 * altrimenti ToolError. Un periodo dentro un solo giorno da' una fetta sola uguale al periodo.
 */
export function splitIntoDays(startMs: number, endMs: number, tz: string): DaySlice[] {
  if (!Number.isFinite(startMs) || !Number.isFinite(endMs)) throw new ToolError('Start and end of the outing must be valid instants');
  if (endMs <= startMs) throw new ToolError(`The end of the outing (${formatInstant(endMs, tz)}) must be after its start (${formatInstant(startMs, tz)})`);
  const slices: DaySlice[] = [];
  let day = localDateOf(startMs, tz);
  let sliceStart = startMs;
  while (sliceStart < endMs) {
    const midnight = nextMidnight(day, tz);
    // un fuso senza la mezzanotte (salto d'ora alle 00:00) non deve mai far tornare indietro il ciclo
    if (midnight <= sliceStart) throw new ToolError(`Cannot compute the day boundaries in time zone ${tz}`);
    slices.push({ day, startMs: sliceStart, endMs: Math.min(midnight, endMs) });
    sliceStart = midnight;
    day = addDays(day, 1);
  }
  return slices;
}
