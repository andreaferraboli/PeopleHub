/**
 * Giochi: risposte salvate dalla sezione Giochi dell'app (gameAnswers), solo lettura.
 */
import { z } from 'zod';
import type { Doc } from '../store.js';
import { clock, defineTool, docIdSchema, page, pagination } from './helpers.js';
import { byId, fullName, GAME_KEYS, gameAnswerView, num, str } from './views.js';

export const listGameAnswers = defineTool({
  name: 'list_game_answers',
  title: 'List game answers',
  description:
    'Answers recorded by the Games section of the app, most recent first (one row per question answered): game (piu_meno, questo_quello, trentasei, regali), sessionId of the match, itemId, category, prompt, real answer, guess, outcome (match/close/miss or null), fact and instant (at). Filter by personId and/or game.',
  input: {
    personId: docIdSchema.optional(),
    game: z.enum(GAME_KEYS).optional(),
    ...pagination,
  },
  readOnly: true,
  handler: async (args, ctx) => {
    const [answers, people, clk] = await Promise.all([ctx.store.all('gameAnswers'), ctx.store.all('people'), clock(ctx)]);
    const peopleById = byId(people);
    const rows = answers
      .filter((a) => !args.personId || str(a.personId) === args.personId)
      .filter((a) => !args.game || str(a.game) === args.game)
      .sort((a, b) => (num(b.at) ?? 0) - (num(a.at) ?? 0))
      .map((a: Doc) => {
        const p = peopleById.get(str(a.personId));
        return { ...gameAnswerView(a, clk.tz), personName: p ? fullName(p) : '(deleted person)' };
      });
    return { timeZone: clk.tz, ...page(rows, args.limit, args.offset) };
  },
});
