import { clsx, type ClassValue } from 'clsx'
import { twMerge } from 'tailwind-merge'

export function cn(...inputs: ClassValue[]) {
    return twMerge(clsx(inputs))
}

/** Same ids in the same order. */
export function same(a: readonly string[], b: readonly string[]) {
    return a.length === b.length && a.every((id, i) => id === b[i])
}
