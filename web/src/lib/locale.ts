import type { Card, Language } from '@/game/decks'
import type { Game } from '@/game/rules'
import type { Screen } from '@/game/view'

const categories: Record<string, string> = {
    Abitudini: 'Habits',
    Amore: 'Love',
    Aspetto: 'Looks',
    Benessere: 'Wellness',
    Carattere: 'Personality',
    Casa: 'Home',
    Cibo: 'Food',
    'Cibo e vino': 'Food & wine',
    Comunicazione: 'Communication',
    Esperienze: 'Experiences',
    'Fatto a mano': 'Handmade',
    'Film e serie': 'Movies & TV',
    'Libri e cultura': 'Books & culture',
    Musica: 'Music',
    Oggetti: 'Things',
    Piccante: 'Spicy',
    Romanticismo: 'Romance',
    Tecnologia: 'Tech',
    'Tempo libero': 'Free time',
    Viaggi: 'Travel',
    'Vita insieme': 'Life together',
    Weekend: 'Weekend',
    'Indizi · Rituali': 'Little rituals',
    'Indizi · Curiosità': 'Curiosities',
    'Indizi · Scelte': 'Everyday choices',
    'Indizi · Piccante': 'Spicy clues',
    'Coppia · Cura': 'Caring for each other',
    'Coppia · Quotidiano': 'Everyday life',
    'Coppia · Progetti': 'Future plans',
    'Coppia · Piccante': 'Spicy priorities',
}
const games: Record<Game, [string, string]> = {
    questo_quello: ['Questo o quello', 'This or that'],
    regali: ['Regali', 'Gifts'],
    indizi: ['Indizi', 'Hidden clues'],
    priorita: ['Priorità', 'Priorities'],
    piu_meno: ['Più / Meno', 'More / Less'],
}

export const screens: Record<Screen, [string, string]> = {
    home: ['Home', 'Home'],
    names: ['Scegli il nome', 'Choose a name'],
    custom: ['Non sono in lista', 'Not on the list'],
    gender: ['Genere', 'Gender'],
    lobby: ['Sala d’attesa', 'Lobby'],
    countdown: ['Conto alla rovescia', 'Countdown'],
    answer: ['Rispondi', 'Answer'],
    waiting: ['Attesa', 'Waiting'],
    guess: ['Indovina', 'Guess'],
    waitingGuess: ['Attesa dopo la previsione', 'Waiting after guessing'],
    protagonist: ['Protagonista', 'In the spotlight'],
    reveal: ['Svelamento', 'Reveal'],
    ranking: ['Classifica', 'Leaderboard'],
    podium: ['Podio', 'Podium'],
    wrapped: ['Wrapped', 'Wrapped'],
    awards: ['Premi di gruppo', 'Group awards'],
    offline: ['Offline', 'Offline'],
    expired: ['Partita scaduta', 'Game expired'],
}
/**
 * Readable form of a vote code: the option label, or "1° X, 2° Y" for a Priorità pair.
 * Emoji only for single options that carry one. Unknown codes read as an empty text.
 */
export function choice(card: Card, code: string | undefined, lang: Language) {
    if (!code) return { text: '', emoji: undefined }
    const option = (c: string) => card.options.find((o) => o.code === c)
    if (card.game === 'priorita') {
        const marks = lang === 'it' ? ['1°', '2°'] : ['1st', '2nd']
        const text = code
            .split(',')
            .map((c, i) => (option(c) ? `${marks[i] ?? i + 1 + '.'} ${option(c)!.label}` : ''))
            .filter(Boolean)
            .join(', ')
        return { text, emoji: undefined }
    }
    const found = option(code)
    return { text: found?.label ?? '', emoji: found?.emoji }
}

export function locale(lang: Language) {
    const t = (it: string, en: string) => (lang === 'it' ? it : en)
    return {
        t,
        game: (key: Game) => t(...games[key]),
        screenName: (key: Screen) => t(...screens[key]),
        category: (key: string) => (lang === 'it' ? key.split(' · ').at(-1) : (categories[key] ?? key)),
        choice: (card: Card, code?: string) => choice(card, code, lang),
        points: (n: number) => n.toLocaleString(lang) + ' ' + t('pt', 'pts'),
    }
}
