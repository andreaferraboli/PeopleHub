import { motion, useReducedMotion } from 'motion/react'

// Three foil playing cards with an engraved rosette around the PeopleHub star.
import { ArtLayer } from './Illustrations'

export function CardFan() {
    const reduced = useReducedMotion()
    return (
        <div
            aria-hidden
            className="relative mx-auto h-[clamp(138px,25dvh,224px)] w-full animate-[float_6.5s_ease-in-out_infinite]"
        >
            <svg viewBox="0 0 340 226" className="size-full overflow-visible text-gold">
                <defs>
                    <linearGradient id="foil" x2=".8" y2="1">
                        <stop stopColor="var(--color-paper)" />
                        <stop offset=".31" stopColor="currentColor" />
                        <stop offset=".7" stopColor="color-mix(in srgb,var(--color-gold),white 47%)" />
                        <stop offset="1" stopColor="currentColor" />
                    </linearGradient>
                    <linearGradient id="velvet" x2=".3" y2="1">
                        <stop stopColor="color-mix(in srgb,var(--color-hi),var(--color-gold) 18%)" />
                        <stop offset=".75" stopColor="var(--color-surface)" />
                    </linearGradient>
                    <path id="spark" d="M0 -34 C4 -7 7 -4 30 0 Q5 4 0 34 Q-4 5 -30 0 Q-4 -4 0 -34Z" />
                </defs>
                {[-1, 1, 0].map((side, i) => (
                    <motion.g
                        key={side}
                        style={{
                            transformOrigin: '170px 190px',
                            filter: 'drop-shadow(0 10px 12px rgb(0 0 0 / 48%))',
                        }}
                        initial={reduced ? false : { opacity: 0, y: 24, rotate: 0 }}
                        animate={{ opacity: 1, y: side ? 17 : 0, x: side * 34, rotate: side * 24 }}
                        transition={{ type: 'spring', stiffness: 150, damping: 17, delay: i * 0.08 }}
                    >
                        <ArtLayer id={side ? 'web_fan_side' : 'web_fan_center'} x={108} y={12} width={124} height={180}>
                        <rect
                            x="108"
                            y="12"
                            width="124"
                            height="180"
                            rx="17"
                            fill={side ? 'url(#velvet)' : 'url(#foil)'}
                            stroke="url(#foil)"
                        />
                        <g color={side ? 'var(--color-gold)' : 'var(--color-ink)'}>
                            <g stroke="currentColor" fill="none" strokeWidth=".7">
                                <rect x="115" y="19" width="110" height="166" rx="12" opacity=".6" />
                                <rect x="119" y="23" width="102" height="158" rx="9" opacity=".32" />
                                {Array.from({ length: 18 }, (_, j) => (
                                    <ellipse
                                        key={j}
                                        cx="170"
                                        cy="102"
                                        rx="42"
                                        ry="20"
                                        transform={`rotate(${j * 10} 170 102)`}
                                        opacity=".42"
                                    />
                                ))}
                                <circle cx="170" cy="102" r="46" opacity=".5" />
                            </g>
                            <g fill="currentColor">
                                <use href="#spark" transform="translate(170 102) scale(.8)" />
                                <use href="#spark" transform="translate(133 38) scale(.25)" />
                                <use href="#spark" transform="translate(207 166) scale(.25)" />
                            </g>
                        </g>
                        </ArtLayer>
                    </motion.g>
                ))}
                <use href="#spark" fill="url(#foil)" transform="translate(50 42) scale(.4)" />
                <use href="#spark" fill="url(#foil)" transform="translate(294 24) scale(.25)" />
                <use href="#spark" fill="url(#foil)" transform="translate(310 140) scale(.45)" />
            </svg>
        </div>
    )
}
