import type { Language } from '@/game/decks'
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
    'Coppia · Cura': 'Caring for each other',
    'Coppia · Quotidiano': 'Everyday life',
    'Coppia · Progetti': 'Future plans',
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
export function locale(lang: Language) {
    const t = (it: string, en: string) => (lang === 'it' ? it : en)
    return {
        t,
        game: (key: Game) => t(...games[key]),
        screenName: (key: Screen) => t(...screens[key]),
        category: (key: string) => (lang === 'it' ? key.split(' · ').at(-1) : (categories[key] ?? key)),
        points: (n: number) => n.toLocaleString(lang) + ' ' + t('pt', 'pts'),
    }
}
