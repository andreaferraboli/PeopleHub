/** A release always commits exactly the direction lit up during the drag. */
export function giftSwipe({ x, y }: { x: number; y: number }) {
    const threshold = 65
    if (Math.abs(x) > Math.abs(y) && Math.abs(x) > threshold) return x > 0 ? 'yes' : 'no'
    if (y < -threshold && -y > Math.abs(x)) return 'maybe'
    return undefined
}
