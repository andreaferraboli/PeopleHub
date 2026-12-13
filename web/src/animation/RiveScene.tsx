import { lazy, Suspense, useState } from 'react'
import { useReducedMotion } from 'motion/react'
import { MotionScene } from './MotionScene'

export type Scene =
    | { name: 'Podium'; place: number }
    | { name: 'Countdown'; value: number }
    | { name: 'TimerRing'; progress: number; urgent: boolean }
    | { name: 'RevealBurst'; correct: boolean }
    | { name: 'Streak'; count: number }
    | { name: 'Badge'; kind: number }
    | { name: 'Crown' | 'JoinPop' | 'Spotlight' | 'Confetti' }

// Don't request the runtime at all in builds without peoplehub_group.riv.
const Player = __GROUP_RIVE__
    ? lazy(() => import('./RivePlayer').catch(() => ({ default: () => <></> })))
    : null

function SceneContent({ scene }: { scene: Scene }) {
    const [status, setStatus] = useState<'loading' | 'ready' | 'failed'>('loading')
    const reduced = useReducedMotion()
    if (!Player || !__GROUP_RIVE__ || reduced || status === 'failed') {
        return <MotionScene scene={scene} reduced={!!reduced} />
    }

    return (
        <div className="relative size-full">
            {status === 'loading' && <MotionScene scene={scene} reduced={false} />}
            <Suspense fallback={null}>
                <Player scene={scene} src={__GROUP_RIVE__} onStatus={setStatus} />
            </Suspense>
        </div>
    )
}

/** Decorative layer. The screen owns the hit targets, timer and accessible labels. */
export function RiveScene(props: Scene & { className?: string }) {
    return (
        <div aria-hidden="true" className={props.className} style={{ pointerEvents: 'none' }}>
            <SceneContent key={props.name} scene={props} />
        </div>
    )
}
