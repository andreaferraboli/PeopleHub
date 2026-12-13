// Adapted from shadcn/ui, New York. A single input keeps native paste and selection.
import { useContext, type ComponentProps } from 'react'
import { OTPInput, OTPInputContext } from 'input-otp'
import { cn } from '@/lib/utils'

export function InputOTP({ containerClassName, ...props }: ComponentProps<typeof OTPInput>) {
    return (
        <OTPInput
            containerClassName={cn('flex w-full gap-1.5 sm:gap-2', containerClassName)}
            {...props}
        />
    )
}
export function InputOTPSlot({ index }: { index: number }) {
    const { char, isActive, hasFakeCaret } = useContext(OTPInputContext).slots[index]
    return (
        <div
            aria-hidden
            data-active={isActive}
            className="glass grid h-16 flex-1 place-items-center rounded-tile text-2xl font-medium uppercase data-[active=true]:border-gold data-[active=true]:bg-gold/10"
        >
            {char ??
                (hasFakeCaret ? (
                    <span className="h-6 w-px bg-gold" />
                ) : (
                    <span className="h-0.5 w-3 rounded-full bg-muted/50" />
                ))}
        </div>
    )
}
