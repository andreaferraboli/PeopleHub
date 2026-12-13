import { useId, type CSSProperties } from 'react'
import { Compass, Eye, Heart, Moon, Play, Sparkles, Timer, Trophy, Users } from 'lucide-react'
import type { Scene } from './RiveScene'
import './scenes.css'

const badgeIcons = [Users, Eye, Heart, Compass, Sparkles, Moon, Timer, Trophy]
const star = 'M0 -7 Q.8 -1 5 0 Q.8 1 0 7 Q-.8 1 -5 0 Q-.8 -1 0 -7'

// Grouped orbits keep the number of animated layers independent of the number of sparks.
function Sparks({ radius = 49 }: { radius?: number }) {
    return (
        <g fill="currentColor">
            {[0, 1].map((band) => (
                <g key={band} className={band ? 'spark-dust' : 'spark-light'}>
                    {[0, 1, 2, 3].map((i) => (
                        <g key={i} transform={`rotate(${i * 90 + 22 + band * 35} 60 60)`}>
                            <g transform={`translate(60 ${60 - radius + (i % 2) * 4})`}>
                                {band ? <circle r={1 + (i % 2)} /> : <path d={star} />}
                            </g>
                        </g>
                    ))}
                </g>
            ))}
        </g>
    )
}

function TimerRing({ progress, urgent }: Extract<Scene, { name: 'TimerRing' }>) {
    const id = useId()
    const angle = 360 * Math.max(0, Math.min(1, progress))
    // Rotate two fixed semicircles inside stationary windows. Only the transforms change.
    return (
        <svg viewBox="0 0 56 56" className="size-full fill-none text-gold">
            <circle cx="28" cy="28" r="25" strokeWidth="3" className="stroke-paper/15" />
            <g className={urgent ? 'dial-pulse' : ''}>
                {[0, 1].map((half) => (
                    <g key={half}>
                        <clipPath id={id + half}>
                            <rect x={half ? 0 : 28} width="28" height="56" />
                        </clipPath>
                        <g clipPath={`url(#${id + half})`}>
                            <path
                                d="M28 53A25 25 0 0 1 28 3"
                                stroke="currentColor"
                                strokeWidth="3"
                                transform={`rotate(${half ? Math.max(angle, 180) : Math.min(angle, 180)} 28 28)`}
                            />
                        </g>
                    </g>
                ))}
                {angle > 0 && (
                    <g transform={`rotate(${angle} 28 28)`}>
                        <circle cx="28" cy="3" r="3" fill="currentColor" />
                        <circle cx="28" cy="3" r="1.8" className="fill-paper" />
                    </g>
                )}
            </g>
        </svg>
    )
}

function Confetti() {
    return (
        <div className="relative size-full overflow-hidden">
            {Array.from({ length: 48 }, (_, i) => (
                <span
                    key={i}
                    className={`shower absolute ${i % 3 === 0 ? 'text-paper' : 'text-gold'}`}
                    style={
                        {
                            left: `${(i * 37) % 100}%`,
                            top: `${((i * 13) % 42) - 27}%`,
                            '--drift': `${(i % 2 ? 1 : -1) * (18 + i)}px`,
                            '--turn': `${i * 43}deg`,
                            animationDuration: `${1.25 + (i % 6) * 0.11}s`,
                        } as CSSProperties
                    }
                >
                    {i % 7 === 0 ? (
                        <svg width="16" height="20" viewBox="-6 -8 12 16">
                            <path d={star} fill="currentColor" />
                        </svg>
                    ) : (
                        <span
                            className={`block bg-current ${i % 4 ? 'h-3.5 w-1.5 rounded-xs' : 'size-2 rounded-full'}`}
                        />
                    )}
                </span>
            ))}
        </div>
    )
}

function Spotlight() {
    const id = useId()
    return (
        <svg
            viewBox="0 0 360 640"
            preserveAspectRatio="none"
            className="mx-auto h-full w-full max-w-2xl text-gold"
        >
            <defs>
                <linearGradient id={id} x2="0" y2="1">
                    <stop stopColor="currentColor" stopOpacity=".48" />
                    <stop offset="1" stopColor="currentColor" stopOpacity=".015" />
                </linearGradient>
                <radialGradient id={id + 'pool'}>
                    <stop stopColor="currentColor" stopOpacity=".2" />
                    <stop offset="1" stopColor="currentColor" stopOpacity="0" />
                </radialGradient>
            </defs>
            <g className="spot-sweep">
                <g fill={`url(#${id})`}>
                    <path d="M161 0H199L337 480H23Z" />
                    <path d="M168 0H176L120 390H60ZM188 0H192L270 310H248Z" opacity=".48" />
                </g>
                <ellipse cx="180" cy="480" rx="177" ry="48" fill={`url(#${id}pool)`} />
                <ellipse
                    cx="180"
                    cy="480"
                    rx="157"
                    ry="36"
                    stroke="currentColor"
                    strokeOpacity=".27"
                    fill="none"
                />
                <g transform="translate(120 255)" opacity=".68">
                    <Sparks radius={94} />
                </g>
            </g>
            <ellipse cx="180" cy="0" rx="20" ry="5" className="fill-paper" />
        </svg>
    )
}

function Lighting({ id }: { id: string }) {
    return (
        <defs>
            <linearGradient id={id} x2=".82" y2="1">
                <stop stopColor="currentColor" />
                <stop
                    offset=".32"
                    stopColor="color-mix(in srgb, currentColor 32%, var(--color-paper))"
                />
                <stop offset=".63" stopColor="currentColor" />
                <stop offset="1" stopColor="color-mix(in srgb, currentColor 58%, var(--color-ink))" />
            </linearGradient>
            <radialGradient id={id + 'halo'}>
                <stop stopColor="currentColor" stopOpacity=".42" />
                <stop offset="1" stopColor="currentColor" stopOpacity="0" />
            </radialGradient>
        </defs>
    )
}

// Keep the coin, ribbons and sparks on separate composited layers during rapid story changes.
function Badge({ kind }: { kind: number }) {
    const Icon = badgeIcons[kind] ?? Trophy
    const id = useId()
    return (
        <div className="relative size-full text-gold">
            <div className="badge-mint absolute inset-0">
                <svg viewBox="0 0 120 120" className="badge-ribbons absolute size-full">
                    <path
                        d="M39 62L20 115L37 109L45 119L59 73L75 119L83 109L100 115L80 62Z"
                        className="fill-paper"
                    />
                    <path d="M42 67L25 113M77 67L94 113" stroke="currentColor" strokeWidth="2" />
                    <path d="M31 85L39 63H80L89 85Q60 99 31 85" className="fill-ink/25" />
                </svg>
                <svg viewBox="0 0 120 120" className="absolute size-full" fill={`url(#${id})`}>
                    <Lighting id={id} />
                    <circle cx="60" cy="50" r="50" fill={`url(#${id}halo)`} />
                    <circle cx="60" cy="50" r="37" className="stroke-paper" strokeWidth=".6" />
                    <circle cx="60" cy="50" r="33" className="fill-ink/45 stroke-paper/80" />
                    <circle cx="60" cy="50" r="31" />
                    <circle
                        cx="60"
                        cy="50"
                        r="28"
                        fill="none"
                        className="stroke-ink/40"
                        strokeDasharray=".8 2.4"
                    />
                    <Icon x="43" y="33" size="34" className="text-hi" />
                </svg>
                <div className="absolute top-[11.67%] left-[20%] size-3/5 overflow-hidden rounded-full">
                    <div className="badge-shine size-full" />
                </div>
            </div>
            <svg viewBox="0 0 120 120" className="badge-sparks absolute size-full">
                <Sparks radius={54} />
            </svg>
        </div>
    )
}

function Shine() {
    return <path className="foil-shine fill-paper" d="M-16 0H0L-48 120H-64ZM5 0H9L-39 120H-43Z" />
}

function Crown({ foil }: { foil: string }) {
    const clip = useId()
    const shape = 'M24 86L15 41L41 58L60 23L79 58L105 41L96 86Z'
    return (
        <g className="crown-drop" fill={foil}>
            <path d={shape} className="stroke-paper/70" />
            <path d="M24 86L41 58L54 86L79 58L96 86Z" className="fill-ink/15" />
            <path d="M60 51L66 63L60 75L54 63Z" className="fill-hi" />
            <rect x="22" y="83" width="76" height="11" rx="5" className="stroke-paper/80" />
            {[15, 60, 105].map((x) => (
                <circle key={x} cx={x} cy={x === 60 ? 22 : 40} r="5" className="stroke-paper/70" />
            ))}
            <clipPath id={clip}>
                <path d={shape} />
            </clipPath>
            <g clipPath={`url(#${clip})`}>
                <Shine />
            </g>
        </g>
    )
}

function Podium({ place, foil }: { place: number; foil: string }) {
    const id = useId()
    return (
        <g className="podium-rise">
            <linearGradient id={id} x2="0" y2="1">
                <stop stopColor="currentColor" stopOpacity=".84" />
                <stop offset="1" stopColor="currentColor" stopOpacity={place === 1 ? '.2' : '.14'} />
            </linearGradient>
            <path d="M4 20H116V120H4Z" fill={`url(#${id})`} />
            <path d="M15 22V120M20 22V120M100 22V120M105 22V120" className="stroke-paper/30" />
            <ellipse cx="60" cy="20" rx="56" ry="10" fill={foil} className="stroke-paper/70" />
            <text x="60" y="92" textAnchor="middle" fontSize="68" className="fill-ink font-serif">
                {place}
            </text>
            <g transform="translate(88 18)">
                <path d={star} className="spark-glint fill-paper" />
            </g>
        </g>
    )
}

function Countdown({ value, foil }: { value: number; foil: string }) {
    return (
        <>
            <circle cx="60" cy="60" r="48" className="fill-surface stroke-gold/40" />
            <g className="dial-turn" stroke={foil} fill="none" strokeLinecap="round">
                <path d="M60 9A51 51 0 0 1 101 90M60 111A51 51 0 0 1 19 30" strokeWidth="2" />
                <path transform="translate(60 9)" d={star} fill={foil} />
            </g>
            {Array.from({ length: 12 }, (_, i) => (
                <path
                    key={i}
                    transform={`rotate(${i * 30} 60 60)`}
                    d={i % 3 ? 'M60 17V19' : 'M60 16V22'}
                    stroke={foil}
                    strokeWidth="1.5"
                />
            ))}
            <g className="dial-tick">
                {value === 0 ? (
                    <Play x="40" y="38" size="44" fill={foil} />
                ) : (
                    <text
                        textAnchor="middle"
                        x="60"
                        y="82"
                        fontSize="63"
                        className="fill-paper font-medium"
                    >
                        {value}
                    </text>
                )}
            </g>
        </>
    )
}

function Burst({ correct, foil }: { correct: boolean; foil: string }) {
    return (
        <g className={correct ? 'burst-match' : 'burst-miss'}>
            <Sparks />
            <g className="burst-rays" stroke="currentColor" strokeWidth="2.5" strokeLinecap="round">
                {Array.from({ length: 8 }, (_, i) => (
                    <path key={i} transform={`rotate(${45 * i} 60 60)`} d="M60 6V20" />
                ))}
            </g>
            <g className="burst-seal">
                <circle cx="60" cy="60" r="30" fill={foil} />
                <circle cx="60" cy="60" r="26" fill="none" className="stroke-ink/25" />
                <path
                    d={correct ? 'M47 60L56 69L74 50' : 'M50 50L70 70M70 50L50 70'}
                    className="stroke-hi"
                    strokeWidth="6"
                    strokeLinecap="round"
                    strokeLinejoin="round"
                    fill="none"
                />
            </g>
        </g>
    )
}

function Flame({ count, foil }: { count: number; foil: string }) {
    return (
        <g
            transform={`translate(60 105) scale(${Math.min(1, 0.78 + count * 0.055)}) translate(-60 -105)`}
        >
            <g className="flame-ignite">
                <path
                    fill={foil}
                    d="M60 108C17 108 12 70 33 42Q34 54 43 60Q59 32 47 7Q76 22 80 54Q88 49 90 38C114 77 94 108 60 108Z"
                />
                <path
                    className="flame-core fill-paper"
                    d="M60 106Q35 101 50 76L55 85Q65 71 63 58Q92 97 60 106Z"
                />
            </g>
        </g>
    )
}

// Transient overlays disappear at rest. The other illustrations keep their final pose.
export function MotionScene({ scene, reduced }: { scene: Scene; reduced: boolean }) {
    const id = useId()
    const foil = `url(#${id})`
    switch (scene.name) {
        case 'Badge':
            return <Badge key={scene.kind} kind={scene.kind} />
        case 'TimerRing':
            return <TimerRing {...scene} />
        case 'Confetti':
            return reduced ? null : <Confetti />
        case 'Spotlight':
            return <Spotlight />
        case 'JoinPop':
            return reduced ? null : (
                <svg viewBox="0 0 120 120" className="join-pop size-full text-gold">
                    <circle
                        cx="60"
                        cy="60"
                        r="47"
                        fill="none"
                        stroke="currentColor"
                        strokeWidth="2"
                        opacity=".6"
                    />
                    <Sparks radius={52} />
                    <circle cx="97" cy="82" r="13" className="fill-paper" />
                    <path
                        d="M91 82H103M97 76V88"
                        className="stroke-hi"
                        strokeWidth="4"
                        strokeLinecap="round"
                    />
                </svg>
            )
        case 'RevealBurst':
            if (reduced) return null
    }

    const muted =
        (scene.name === 'RevealBurst' && !scene.correct) ||
        (scene.name === 'Podium' && scene.place !== 1)
    const pose = scene.name === 'Countdown' ? scene.value : scene.name
    return (
        <svg
            key={pose}
            viewBox="0 0 120 120"
            className={`size-full overflow-visible ${muted ? 'text-muted' : 'text-gold'}`}
        >
            <Lighting id={id} />
            {scene.name !== 'RevealBurst' && scene.name !== 'Podium' && (
                <circle cx="60" cy="60" r="60" fill={`url(#${id}halo)`} />
            )}
            {scene.name === 'Crown' && <Crown foil={foil} />}
            {scene.name === 'Podium' && <Podium place={scene.place} foil={foil} />}
            {scene.name === 'Countdown' && <Countdown value={scene.value} foil={foil} />}
            {scene.name === 'Streak' && <Flame count={scene.count} foil={foil} />}
            {scene.name === 'RevealBurst' && <Burst correct={scene.correct} foil={foil} />}
            {(scene.name === 'Crown' || scene.name === 'Streak') && <Sparks radius={54} />}
        </svg>
    )
}
