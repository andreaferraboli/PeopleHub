// Adapted from shadcn/ui, New York.
import type { ComponentProps } from 'react'
import { cva, type VariantProps } from 'class-variance-authority'
import { Slot } from '@radix-ui/react-slot'
import { cn } from '@/lib/utils'

const buttonVariants = cva(
    'inline-flex min-h-12 min-w-12 items-center justify-center gap-2 rounded-full font-semibold text-[15px] leading-5 transition active:scale-[.97] disabled:pointer-events-none disabled:opacity-45 [&_svg]:shrink-0 [&_svg:not([class*="size-"])]:size-5',
    {
        variants: {
            variant: {
                default: 'bg-gold text-ink shadow-glow hover:brightness-110',
                secondary: 'glass hover:bg-white/10',
                ghost: 'text-muted hover:text-paper hover:bg-white/5',
                soft: 'bg-gold/15 text-gold hover:bg-gold/20',
            },
            size: {
                default: 'px-5 py-3',
                lg: 'w-full min-h-14 px-6 py-4',
                icon: 'size-12',
            },
        },
        defaultVariants: { variant: 'default', size: 'default' },
    },
)
export function Button({
    className,
    variant,
    size,
    asChild,
    ...props
}: ComponentProps<'button'> & VariantProps<typeof buttonVariants> & { asChild?: boolean }) {
    const Comp = asChild ? Slot : 'button'
    return (
        <Comp
            data-slot="button"
            className={cn(buttonVariants({ variant, size }), className)}
            {...props}
        />
    )
}
