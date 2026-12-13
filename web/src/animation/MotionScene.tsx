import { useId } from 'react'
import { Compass, Eye, Heart, Moon, Play, Sparkles, Timer, Trophy, Users } from 'lucide-react'
import { motion } from 'motion/react'
import type { Scene } from './RiveScene'

const pop = { type: 'spring', stiffness: 280, damping: 16 } as const
const badgeIcons = [Users, Eye, Heart, Compass, Sparkles, Moon, Timer, Trophy]

function TimerRing({
    scene,
    reduced,
}: {
    scene: Extract<Scene, { name: 'TimerRing' }>
    reduced: boolean
}) {
    const pulse = scene.urgent && !reduced
    return (
        <motion.svg
            viewBox="0 0 56 56"
            className="size-full -rotate-90 fill-none stroke-current text-gold"
            animate={{ opacity: pulse ? [1, 0.55, 1] : 1 }}
            transition={pulse ? { duration: 0.6, repeat: 4 } : { duration: 0 }}
        >
            <circle cx="28" cy="28" r="25" strokeWidth="3" className="stroke-paper/15" />
            <circle
                cx="28"
                cy="28"
                r="25"
                strokeWidth="3"
                strokeLinecap="round"
                pathLength="1"
                strokeDasharray="1"
                strokeDashoffset={1 - scene.progress}
                opacity={scene.progress > 0 ? 1 : 0}
            />
        </motion.svg>
    )
}

function Confetti() {
    return (
        <div className="relative size-full overflow-hidden">
            {Array.from({ length: 48 }, (_, i) => (
                <motion.span
                    key={i}
                    className={`absolute -top-4 h-3 w-1.5 rounded-xs ${i % 3 === 0 ? 'bg-paper' : 'bg-gold'}`}
                    style={{ left: `${(i * 37) % 100}%` }}
                    animate={{
                        y: ['0dvh', '108dvh'],
                        x: [0, (i % 2 ? 1 : -1) * (18 + i), 0],
                        rotate: [i * 13, i * 13 + 540],
                        rotateY: i % 2 ? 720 : -720,
                    }}
                    transition={{
                        duration: 1.8 + (i % 7) * 0.18,
                        delay: (i % 11) * 0.09,
                        ease: 'linear',
                    }}
                />
            ))}
        </div>
    )
}

function Burst({ correct }: { correct: boolean }) {
    return (
        <motion.svg
            viewBox="0 0 120 120"
            className={`size-full ${correct ? 'text-gold' : 'text-muted'}`}
            initial={{ scale: 0.2, opacity: 0 }}
            animate={{ scale: 1, opacity: [0, 1, 0] }}
            transition={{ duration: 0.8, ease: [0.2, 0.8, 0.2, 1] }}
        >
            {Array.from({ length: 16 }, (_, i) => (
                <g key={i} transform={`rotate(${22.5 * i} 60 60)`} fill="currentColor">
                    {correct ? (
                        i % 2 ? (
                            <circle cx="60" cy="14" r="1.5" />
                        ) : (
                            <path d="M60 2 Q61 14 65 15 Q61 16 60 25 Q59 16 55 15 Q59 14 60 2" />
                        )
                    ) : (
                        <path d="M60 10 L58 26 L61 24 L60 32 L64 21 L61 23 Z" />
                    )}
                </g>
            ))}
        </motion.svg>
    )
}

/** Motion equivalents also supply static, final poses with reduced motion. */
export function MotionScene({ scene, reduced }: { scene: Scene; reduced: boolean }) {
    const id = useId()
    const foil = `url(#${id})`
    switch (scene.name) {
        case 'TimerRing':
            return <TimerRing scene={scene} reduced={reduced} />
        case 'Confetti':
            return reduced ? null : <Confetti />
        case 'JoinPop':
        case 'RevealBurst':
            return reduced ? null : (
                <Burst correct={scene.name === 'RevealBurst' ? scene.correct : true} />
            )
        case 'Spotlight':
            return (
                <motion.svg
                    className="size-full text-gold"
                    viewBox="0 0 100 100"
                    preserveAspectRatio="none"
                    initial={reduced ? false : { opacity: 0, scaleX: 0.3 }}
                    animate={{ opacity: 1, scaleX: 1 }}
                    transition={{ duration: 0.8 }}
                >
                    <defs>
                        <linearGradient id={id} x2="0" y2="1">
                            <stop stopColor="currentColor" stopOpacity=".32" />
                            <stop offset="1" stopColor="currentColor" stopOpacity="0" />
                        </linearGradient>
                    </defs>
                    <path fill={foil} d="M40 0H60L100 88H0Z" />
                </motion.svg>
            )
        case 'Countdown':
            return (
                <motion.svg
                    viewBox="0 0 120 120"
                    key={scene.value}
                    className="size-full text-gold"
                    initial={reduced ? false : { scale: 1.35, opacity: 0 }}
                    animate={{ scale: 1, opacity: 1 }}
                    transition={pop}
                >
                    <circle cx="60" cy="60" r="56" fill="none" stroke="currentColor" opacity=".3" />
                    {scene.value === 0 ? (
                        <Play x="33" y="30" size="60" fill="currentColor" />
                    ) : (
                        <text
                            textAnchor="middle"
                            x="60"
                            y="90"
                            fontSize="86"
                            fontWeight="500"
                            fill="currentColor"
                        >
                            {scene.value}
                        </text>
                    )}
                </motion.svg>
            )
    }

    const BadgeIcon = scene.name === 'Badge' ? (badgeIcons[scene.kind] ?? Trophy) : Trophy
    const crown = scene.name === 'Crown'
    return (
        <motion.svg
            viewBox="0 0 120 120"
            className="size-full text-gold"
            initial={
                reduced
                    ? false
                    : { y: crown ? -40 : 16, scale: 0.55, opacity: 0, rotate: crown ? -18 : 0 }
            }
            animate={{ y: 0, scale: 1, opacity: 1, rotate: 0 }}
            transition={pop}
        >
            <defs>
                <linearGradient id={id} x2="0.9" y2="1">
                    <stop stopColor="currentColor" />
                    <stop offset=".32" stopColor="var(--color-paper)" />
                    <stop offset=".58" stopColor="currentColor" />
                    <stop
                        offset="1"
                        stopColor="color-mix(in srgb, var(--color-gold) 55%, var(--color-ink))"
                    />
                </linearGradient>
            </defs>
            {scene.name === 'Podium' && (
                <g className={scene.place === 1 ? 'text-gold' : 'text-muted'}>
                    <rect
                        x="4"
                        y="14"
                        width="112"
                        height="106"
                        rx="14"
                        fill="currentColor"
                        opacity=".12"
                    />
                    <rect
                        x="4"
                        y="14"
                        width="112"
                        height="106"
                        rx="14"
                        fill="none"
                        stroke="currentColor"
                        opacity=".36"
                    />
                    <path
                        fill={foil}
                        d="M7 20Q11 14 18 14H102Q109 14 113 20Q106 17 102 17H18Q14 17 7 20"
                    />
                    <motion.text
                        x="60"
                        y="90"
                        fill="currentColor"
                        textAnchor="middle"
                        fontSize="68"
                        fontWeight="500"
                        initial={reduced ? false : { y: -10 }}
                        animate={{ y: 0 }}
                        transition={pop}
                    >
                        {scene.place}
                    </motion.text>
                </g>
            )}
            {crown && (
                <g fill={foil} stroke="currentColor" strokeLinejoin="round">
                    <path d="M20 88L10 36L40 58L60 22L80 58L110 36L100 88Z" />
                    <rect x="21" y="93" width="78" height="7" rx="3" />
                    <path d="M60 54L68 66L60 78L52 66Z" className="fill-ink/60" />
                    {[10, 60, 110].map((x) => (
                        <circle key={x} cx={x} cy={x === 60 ? 17 : 32} r="5" />
                    ))}
                </g>
            )}
            {scene.name === 'Streak' && (
                <motion.g
                    initial={reduced ? false : { scale: 0.4 }}
                    animate={{ scale: Math.min(1, 0.76 + scene.count * 0.05) }}
                    transition={pop}
                >
                    <path
                        fill={foil}
                        d="M60 114C16 110 10 69 36 42Q33 55 48 59Q69 35 50 5Q83 14 85 55Q94 54 94 39C117 70 106 110 60 114Z"
                    />
                    <path
                        className="fill-ink/60"
                        d="M60 109Q37 97 55 79L56 90Q69 80 67 66Q92 94 60 109Z"
                    />
                </motion.g>
            )}
            {scene.name === 'Badge' && (
                <motion.g
                    initial={reduced ? false : { scaleX: 0.1 }}
                    animate={{ scaleX: 1 }}
                    transition={pop}
                >
                    <path
                        d="M41 69L22 114L44 106L53 118L63 77L70 118L80 106L100 114L82 69Z"
                        fill={foil}
                    />
                    <circle cx="60" cy="50" r="45" fill={foil} />
                    <circle cx="60" cy="50" r="40" className="fill-ink/90" />
                    <circle cx="60" cy="50" r="36" fill="none" stroke={foil} strokeDasharray="1 3" />
                    <BadgeIcon x="38" y="28" size="44" strokeWidth="1.6" />
                </motion.g>
            )}
        </motion.svg>
    )
}
