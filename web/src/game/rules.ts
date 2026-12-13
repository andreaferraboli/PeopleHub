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

/** Keep empty rounds as '' in history. Rotate the full roster before skipping timeouts. */
export function rotate(ids: string[], history: string[], eligible: string[] = ids): string | undefined {
    if (!ids.length) return
    const offset = history.length % ids.length
    const circular = ids.slice(offset).concat(ids.slice(0, offset))
    const turns = new Map(
        circular.filter((id) => eligible.includes(id)).map((id) => [id, { count: 0, last: -1 }]),
    )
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
export function valid(game: Game, code: string, optionCount = 5): boolean {
    if (typeof code !== 'string') return false
    const index = (s: string) => /^[0-4]$/.test(s) && Number(s) < optionCount
    switch (game) {
        case 'questo_quello':
            return code === 'a' || code === 'b'
        case 'indizi':
            return index(code)
        case 'regali':
            return ['yes', 'maybe', 'no'].includes(code)
        case 'piu_meno':
            return ['piu', 'indiff', 'meno'].includes(code)
        case 'priorita': {
            const [first, second] = code.split(',')
            return code.length === 3 && index(first) && index(second) && first !== second
        }
    }
}

export function judge(game: Game, actual: string, guess: string) {
    if (actual === guess) return 'match'
    if (game === 'priorita' && actual.split(',')[0] === guess.split(',')[0]) return 'close'
    if (game === 'regali' && [actual, guess].includes('maybe')) return 'close'
    if (game === 'piu_meno' && [actual, guess].includes('indiff')) return 'close'
    return 'miss'
}

function weight(outcome: Score['outcome']) {
    return outcome === 'match' ? 1 : outcome === 'close' ? 0.5 : 0
}

const guessMs = 15000
function attempt(round: Round, id: string) {
    const vote = round.guesses[id]
    if (!vote || !valid(round.game, vote.answer)) return
    if (vote.ms >= 0 && vote.ms <= guessMs) return vote
}

/** A missing star answer voids the turn. Only exact guesses extend a streak. */
export function scoreRound(
    ids: string[],
    round: Round,
    previous: Record<string, Score>,
): Record<string, Score> {
    const result: Record<string, Score> = Object.fromEntries(
        ids.map((id) => [
            id,
            {
                points: previous[id]?.points ?? 0,
                streak: previous[id]?.streak ?? 0,
                delta: 0,
                outcome: null,
            },
        ]),
    )
    const actual = round.answers[round.star]?.answer
    if (!actual || !ids.includes(round.star) || !valid(round.game, actual)) return result

    let sum = 0
    for (const id of ids) {
        if (id === round.star) continue
        const guess = attempt(round, id)
        const score = result[id]
        score.outcome = guess ? judge(round.game, actual, guess.answer) : 'miss'
        const w = weight(score.outcome)
        sum += w
        score.streak = score.outcome === 'match' ? score.streak + 1 : 0
        const speed = guess ? Math.floor((500 * (guessMs - guess.ms)) / guessMs) : 0
        const bonus = 100 * Math.min(5, Math.max(0, score.streak - 1))
        score.delta = Math.floor(w * (1000 + speed)) + bonus
        score.points += score.delta
    }
    const star = result[round.star]
    star.delta = ids.length > 1 ? Math.floor((1000 * sum) / (ids.length - 1)) : 0
    star.points += star.delta
    return result
}

type Totals = { answers: number; guesses: number; matches: number; close: number; misses: number }

/** Personal affinity uses weighted guesses. Category hit rates use exact matches. */
export function wrapped(ids: string[], rounds: Round[], me: string) {
    // Iterating pids in ASCII order breaks all ties without modifying the roster.
    const stats = new Map(
        [...ids].sort().map((id) => [
            id,
            {
                knowsMe: 0,
                knownByMe: 0,
                same: 0,
                minority: 0,
                time: 0,
                matches: 0,
                received: 0,
                receivedWeight: 0,
            },
        ]),
    )
    const categories = new Map<string, Totals>()
    for (const round of rounds) {
        const star = stats.get(round.star)
        const actual = round.answers[round.star]?.answer
        const category = categories.get(round.category) ?? {
            answers: 0,
            guesses: 0,
            matches: 0,
            close: 0,
            misses: 0,
        }
        categories.set(round.category, category)
        const counts = new Map<string, number>()
        for (const id of ids) {
            const code = round.answers[id]?.answer
            if (code && valid(round.game, code)) {
                counts.set(code, (counts.get(code) ?? 0) + 1)
                category.answers++
            }
        }
        const most = Math.max(0, ...counts.values())
        for (const [id, player] of stats) {
            const code = round.answers[id]?.answer
            const count = code && counts.get(code)
            if (count) {
                if (id !== me && code === round.answers[me]?.answer) player.same++
                if (count < most) player.minority++
            }

            if (!star || !actual || !counts.has(actual) || id === round.star) continue
            const guess = attempt(round, id)
            if (!guess) continue
            const outcome = judge(round.game, actual, guess.answer)
            const w = weight(outcome)
            category.guesses++
            star.received++
            star.receivedWeight += w
            if (round.star === me) player.knowsMe += w
            if (id === me) star.knownByMe += w
            if (outcome === 'match') {
                category.matches++
                player.matches++
                player.time += guess.ms
            } else if (outcome === 'close') category.close++
            else category.misses++
        }
    }

    let predictable: Award | null = null
    let mysterious: Award | null = null
    let fastest: Award | null = null
    for (const [id, { received, receivedWeight, matches, time }] of stats) {
        if (received) {
            const value = receivedWeight / received
            if (!predictable || value > predictable.value) predictable = { id, value }
            if (!mysterious || value < mysterious.value) mysterious = { id, value }
        }
        if (matches) {
            const value = time / matches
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

    // Round for presentation only, after comparing unrounded rates.
    function percentage(award: Award | null) {
        return award && { id: award.id, value: Math.round(100 * award.value) }
    }
    return {
        knowsYouBest: highest('knowsMe'),
        youKnowBest: highest('knownByMe'),
        soulmate: highest('same'),
        contrarian: highest('minority'),
        predictable: percentage(predictable),
        mysterious: predictable?.value === mysterious?.value ? null : percentage(mysterious),
        fastest,
        categories: Array.from(categories, ([category, totals]) => ({
            category,
            ...totals,
            percent: totals.guesses ? Math.round((100 * totals.matches) / totals.guesses) : 0,
        })),
    }
}
