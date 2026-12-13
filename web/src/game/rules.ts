export type Game = 'questo_quello' | 'indizi' | 'regali' | 'priorita' | 'piu_meno'
export type Vote = { answer: string; ms: number }
export type Round = {
  game: Game
  category: string
  star: string
  answers: Partial<Record<string, Vote>>
  guesses: Partial<Record<string, Vote>>
  limitMs: number
}
export type Score = {
  points: number
  streak: number
  delta: number
  outcome: 'match' | 'close' | 'miss' | null
}
export type Award = { id: string; value: number }

/** Least turns first, then longest since last turn, then roster order. */
export function rotate(ids: string[], history: string[]): string | undefined {
  const turns = new Map(ids.map(id => [id, { count: 0, last: -1 }]))
  history.forEach((id, index) => {
    const turn = turns.get(id)
    if (turn) {
      turn.count++
      turn.last = index
    }
  })
  let next: string | undefined
  let best = { count: Infinity, last: Infinity }
  for (const [id, turn] of turns) {
    if (turn.count < best.count || (turn.count === best.count && turn.last < best.last)) {
      next = id
      best = turn
    }
  }
  return next
}

// Codes and partial matches follow Android's GameRules and PortraitRules.
// The caller supplies options from the current card in their canonical order.
function valid(game: Game, code: string): boolean {
  switch (game) {
    case 'questo_quello': return code === 'a' || code === 'b'
    case 'indizi': return /^\d+$/.test(code)
    case 'regali': return ['yes', 'maybe', 'no'].includes(code)
    case 'piu_meno': return ['piu', 'indiff', 'meno'].includes(code)
    case 'priorita': {
      const [first, second] = code.split(',')
      return /^\d+,\d+$/.test(code) && first !== second
    }
  }
}

function judge(game: Game, actual: string, guess: string) {
  if (actual === guess) return 'match'
  if (game === 'priorita' && actual.split(',')[0] === guess.split(',')[0]) return 'close'
  if (game === 'regali' && [actual, guess].includes('maybe')) return 'close'
  if (game === 'piu_meno' && [actual, guess].includes('indiff')) return 'close'
  return 'miss'
}

function attempt(round: Round, id: string) {
  const vote = round.guesses[id]
  if (!vote || !valid(round.game, vote.answer)) return
  if (round.limitMs > 0 && vote.ms >= 0 && vote.ms <= round.limitMs) return vote
}

/** A missing star answer voids the turn. Only exact guesses extend a streak. */
export function scoreRound(ids: string[], round: Round, previous: Record<string, Score>): Record<string, Score> {
  const result: Record<string, Score> = Object.fromEntries(ids.map(id => [id, {
    points: previous[id]?.points ?? 0,
    streak: previous[id]?.streak ?? 0,
    delta: 0,
    outcome: null,
  }]))
  const actual = round.answers[round.star]?.answer
  if (!actual || !ids.includes(round.star) || !valid(round.game, actual)) return result

  let matches = 0
  for (const id of ids) {
    if (id === round.star) continue
    const guess = attempt(round, id)
    const score = result[id]
    score.outcome = guess ? judge(round.game, actual, guess.answer) : 'miss'
    if (guess && score.outcome === 'match') {
      matches++
      const speed = Math.round(50 * (1 - guess.ms / round.limitMs))
      score.delta = 100 + speed + 10 * Math.min(score.streak, 5)
      score.streak++
    } else {
      score.delta = score.outcome === 'close' ? 50 : 0
      score.streak = 0
    }
    score.points += score.delta
  }
  const star = result[round.star]
  star.delta = 25 * matches
  star.points += star.delta
  return result
}

type Ratio = { hits: number; total: number }

function percent({ hits, total }: Ratio) {
  return Math.round(100 * hits / total)
}

/** Personal counts, group awards and hit rates among guesses actually submitted. */
export function wrapped(ids: string[], rounds: Round[], me: string) {
  const stats = new Map(ids.map(id => [id, {
    knowsMe: 0, knownByMe: 0, same: 0, minority: 0,
    time: 0, matches: 0, asStar: { hits: 0, total: 0 },
  }]))
  const categories = new Map<string, Ratio>()
  for (const round of rounds) {
    const star = stats.get(round.star)
    const actual = round.answers[round.star]?.answer
    if (!star || !actual || !valid(round.game, actual)) continue

    const counts = new Map<string, number>()
    for (const id of ids) {
      const code = round.answers[id]?.answer
      if (code && valid(round.game, code)) counts.set(code, (counts.get(code) ?? 0) + 1)
    }
    const most = Math.max(...counts.values())
    const category = categories.get(round.category) ?? { hits: 0, total: 0 }
    for (const [id, player] of stats) {
      const code = round.answers[id]?.answer
      const count = code && counts.get(code)
      if (count) {
        if (id !== me && code === round.answers[me]?.answer) player.same++
        if (count < most) player.minority++
      }

      if (id === round.star) continue
      const guess = attempt(round, id)
      if (!guess) continue
      category.total++
      star.asStar.total++
      if (guess.answer !== actual) continue

      category.hits++
      star.asStar.hits++
      player.matches++
      player.time += guess.ms
      if (round.star === me) player.knowsMe++
      if (id === me) star.knownByMe++
    }
    if (category.total) categories.set(round.category, category)
  }

  let predictable: Award | null = null
  let mysterious: Award | null = null
  let fastest: Award | null = null
  for (const [id, { asStar, matches, time }] of stats) {
    if (asStar.total) {
      const value = percent(asStar)
      if (!predictable || value > predictable.value) predictable = { id, value }
      if (!mysterious || value < mysterious.value) mysterious = { id, value }
    }
    if (matches) {
      const value = Math.round(time / matches)
      if (!fastest || value < fastest.value) fastest = { id, value }
    }
  }

  function highest(metric: 'knowsMe' | 'knownByMe' | 'same' | 'minority') {
    let best: Award | null = null
    for (const [id, player] of stats) {
      const value = player[metric]
      if (value > (best?.value ?? 0)) best = { id, value }
    }
    return best
  }

  return {
    knowsYouBest: highest('knowsMe'),
    youKnowBest: highest('knownByMe'),
    soulmate: highest('same'),
    contrarian: highest('minority'),
    predictable,
    mysterious,
    fastest,
    categories: Array.from(categories, ([category, rate]) => ({ category, percent: percent(rate) })),
  }
}
