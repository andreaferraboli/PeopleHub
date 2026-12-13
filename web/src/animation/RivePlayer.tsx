import { useEffect } from 'react'
import { EventType, Fit, Layout, type RiveFile, useRive } from '@rive-app/react-canvas-lite'
import type { Scene } from './RiveScene'

const cover = new Layout({ fit: Fit.Cover })
const contain = new Layout({ fit: Fit.Contain })

type Binding = {
    number?: string
    value?: number
    boolean?: string
    flag?: boolean
    trigger?: 'play' | 'tick'
}

function binding(scene: Scene): Binding {
    switch (scene.name) {
        case 'TimerRing':
            return { number: 'progress', value: scene.progress, boolean: 'urgent', flag: scene.urgent }
        case 'Countdown':
            return { number: 'value', value: scene.value, trigger: 'tick' }
        case 'Podium':
            return { number: 'place', value: scene.place, trigger: 'play' }
        case 'RevealBurst':
            return { boolean: 'correct', flag: scene.correct, trigger: 'play' }
        case 'Streak':
            return { number: 'count', value: scene.count, trigger: 'play' }
        case 'Badge':
            return { number: 'kind', value: scene.kind, trigger: 'play' }
        default:
            return { trigger: 'play' }
    }
}

type PlayerProps = {
    scene: Scene
    file: RiveFile
    onStatus: (status: 'ready' | 'failed') => void
}

export default function RivePlayer({ scene, file, onStatus }: PlayerProps) {
    const { name } = scene
    const { rive, RiveComponent } = useRive({
        riveFile: file,
        artboard: name,
        stateMachine: 'Main',
        autoplay: false,
        autoBind: true,
        shouldDisableRiveListeners: true,
        enableRiveAssetCDN: false,
        layout: name === 'Confetti' || name === 'Spotlight' ? cover : contain,
        onRiveReady: (instance) => {
            instance.volume = 0
        },
        onLoadError: () => onStatus('failed'),
    })

    // Only replay when a binding changes, even when the screen ticks every frame.
    const { number, value, boolean, flag, trigger } = binding(scene)
    useEffect(() => {
        if (!rive) return
        try {
            const vm = rive.viewModelInstance
            if (
                !vm ||
                rive.activeArtboard !== name ||
                rive.defaultViewModel()?.name !== name ||
                !rive.stateMachineNames.includes('Main')
            )
                return onStatus('failed')

            if (number && value !== undefined) {
                const input = vm.number(number)
                if (!input) return onStatus('failed')
                input.value = value
            }
            if (boolean && flag !== undefined) {
                const input = vm.boolean(boolean)
                if (!input) return onStatus('failed')
                input.value = flag
            }
            if (trigger) {
                const action = vm.trigger(trigger)
                if (!action) return onStatus('failed')
                action.trigger()
            }
            if (!rive.isPlaying) {
                rive.play()
            }
        } catch {
            onStatus('failed')
        }
    }, [rive, name, number, value, boolean, flag, trigger, onStatus])

    // A loaded artboard can still be transparent at time zero. Wait for a timed frame
    // after binding, without resubscribing on each TimerRing update.
    useEffect(() => {
        if (!rive) return
        const firstFrame = ({ data }: { data?: unknown }) => {
            if (typeof data !== 'number' || data <= 0) return
            rive.off(EventType.Advance, firstFrame)
            onStatus('ready')
        }
        rive.on(EventType.Advance, firstFrame)
        return () => rive.off(EventType.Advance, firstFrame)
    }, [rive, onStatus])

    return <RiveComponent className="absolute inset-0 size-full" />
}
