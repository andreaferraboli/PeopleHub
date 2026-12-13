import { useEffect, useState } from 'react'
import { useReducedMotion } from 'motion/react'
import { cachedPlayer, loadPlayer } from '@/lib/preload'
import { MotionScene } from './MotionScene'

export type Scene =
    | { name: 'Podium'; place: number }
    | { name: 'Countdown'; value: number }
    | { name: 'TimerRing'; progress: number; urgent: boolean }
    | { name: 'RevealBurst'; correct: boolean }
    | { name: 'Streak'; count: number }
    | { name: 'Badge'; kind: number }
    | { name: 'Crown' | 'JoinPop' | 'Spotlight' | 'Confetti' }

function SceneContent({ scene }: { scene: Scene }) {
    const [status, setStatus] = useState<'loading' | 'ready' | 'failed'>('loading')
    const [player, setPlayer] = useState(cachedPlayer)
    useEffect(() => {
        if (player) return
        let active = true
        void loadPlayer()?.then((assets) => {
            if (active) setPlayer(assets)
        })
        return () => {
            active = false
        }
    }, [player])

    return (
        <div className="relative size-full">
            {status !== 'ready' && <MotionScene scene={scene} reduced={false} />}
            {player && status !== 'failed' && (
                <div className="absolute inset-0" style={{ opacity: status === 'ready' ? 1 : 0 }}>
                    <player.Player scene={scene} file={player.file} onStatus={setStatus} />
                </div>
            )}
        </div>
    )
}

/** Decorative layer. The screen owns the hit targets, timer and accessible labels. */
export function RiveScene(props: Scene & { className?: string }) {
    const reduced = useReducedMotion()
    return (
        <div aria-hidden="true" className={props.className} style={{ pointerEvents: 'none' }}>
            {reduced ? (
                <MotionScene scene={props} reduced />
            ) : (
                <SceneContent key={props.name} scene={props} />
            )}
        </div>
    )
}
