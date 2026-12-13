import { useEffect } from 'react'
import { useReducedMotion } from 'motion/react'
import { screen, type GameView } from '@/game/view'

export function useFeedback(view: GameView | null) {
    const reduced = useReducedMotion()
    const name = view ? screen(view) : null
    const step = view?.phase === 'countdown' ? Math.floor(view.elapsed / 1000) : 0
    const firstPick = view?.firstPick
    useEffect(() => {
        if (!name || reduced || typeof navigator.vibrate !== 'function') return
        if (name === 'reveal' || name === 'podium') navigator.vibrate([45, 60, 65])
        else if (['countdown', 'protagonist', 'waiting', 'waitingGuess'].includes(name) || firstPick)
            navigator.vibrate(18)
    }, [name, reduced, firstPick, step])
}
