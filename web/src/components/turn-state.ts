import { findPlayer, voters, type GameView } from '@/game/view'

/** Voters who already sent, counting my own pick before the controller echoes it in view.voted. */
export function votedSet(view: GameView) {
    const done = new Set(view.voted)
    const mine = view.phase === 'guess' ? view.round.guesses[view.me] : view.round.answers[view.me]
    if (mine && (view.phase === 'answer' || view.phase === 'guess')) done.add(view.me)
    return done
}

/** Names of the voters still missing, in roster order. Empty outside answer and guess. */
export function missingNames(view: GameView) {
    const done = votedSet(view)
    return voters(view)
        .filter((id) => !done.has(id))
        .map((id) => findPlayer(view, id)?.name ?? '')
        .filter(Boolean)
}

export function hostName(view: GameView) {
    return findPlayer(view, view.host)?.name ?? ''
}
