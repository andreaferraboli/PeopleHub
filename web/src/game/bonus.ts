import type { Language } from './decks'
import type { Game } from './rules'
import { locale } from '@/lib/locale'

type Prompt = [it: string, en: string]
const challenges: Record<Game, [Prompt, Prompt, Prompt]> = {
    questo_quello: [
        [
            'Difendete la scelta scartata come avvocati in tribunale. Chi riesce a far cambiare idea al protagonista?',
            'Defend the rejected option like lawyers in court. Who can change the star’s mind?',
        ],
        [
            'Inventate una terza opzione che unisca le prime due. Che nome le date?',
            'Invent a third option that combines the first two. What would you call it?',
        ],
        [
            'Il protagonista sceglie un superpotere da abbinare a ogni opzione. Rifate il voto a voce!',
            'The star gives each option a superpower. Vote again out loud!',
        ],
    ],
    regali: [
        [
            'Fate uno spot di dieci secondi per questo regalo. Infilateci la parola «pinguino».',
            'Pitch this gift in ten seconds. Work in the word “penguin”.',
        ],
        [
            'Immaginate di dover fare questo regalo a costo zero. Cosa mettete nel pacco?',
            'Imagine giving this gift without spending a penny. What goes in the box?',
        ],
        [
            'Scrivete a voce il biglietto per questo regalo, una parola a testa. Dopo due giri si firma!',
            'Compose the gift note aloud, one word each. Sign it after two laps!',
        ],
    ],
    indizi: [
        [
            'Qualcuno mimi una delle opzioni. Gli altri hanno un solo tentativo per indovinarla.',
            'Act out one of the options. Everyone else gets one guess.',
        ],
        [
            'Descrivete la scelta del protagonista senza usare nessuna parola della risposta.',
            'Describe the star’s choice without using any of the words in the answer.',
        ],
        [
            'Aggiungete un imprevisto alla scena. Il protagonista sceglierebbe ancora la stessa cosa?',
            'Add a plot twist to the scene. Would the star still make the same choice?',
        ],
    ],
    priorita: [
        [
            'Asta lampo! Avete dieci monete a testa da dividere tra le due priorità. Al tre, dite quanto offrite per la prima.',
            'Flash auction! Split ten coins between the two priorities. On three, say your bid for the first.',
        ],
        [
            'Inventate una situazione in cui la seconda scelta balza al primo posto.',
            'Invent a situation that would move the second choice into first place.',
        ],
        [
            'Avete un solo gesto per realizzare entrambe le priorità. Quale proponete?',
            'You get one gesture to deliver both priorities. What would you do?',
        ],
    ],
    piu_meno: [
        [
            'Da domani succede il doppio delle volte. Raccontate la prima giornata come una telecronaca.',
            'From tomorrow this happens twice as often. Narrate the first day like a sports commentator.',
        ],
        [
            'Inventate un telecomando per questa abitudine. Oltre a più e meno, che tasto aggiungete?',
            'Invent a remote control for this habit. Besides plus and minus, what button would you add?',
        ],
        [
            'Immaginate un mese intero senza questa cosa. Chi ne sentirebbe la mancanza per primo?',
            'Imagine a whole month without this. Who would miss it first?',
        ],
    ],
}

type Guess = 'match' | 'close' | 'miss' | 'none'
function twist(votes: Guess[]): Prompt {
    if (votes.includes('match'))
        return [
            'Chi ha indovinato racconti due indizi, uno vero e uno inventato. Il protagonista smaschera quello falso!',
            'Someone who guessed right gives two clues, one real and one made up. Can the star spot the fake?',
        ]
    if (votes.includes('close'))
        return [
            'Chi ci è andato vicino provi a spiegare la differenza in tre parole. Il protagonista è d’accordo?',
            'Someone who came close explains the difference in three words. Does the star agree?',
        ]
    if (votes.includes('miss'))
        return [
            'Il protagonista rivela un indizio che avrebbe aiutato a indovinare. Chi lo aveva già notato?',
            'The star reveals a clue that would have helped. Who had already spotted it?',
        ]
    return [
        'Il protagonista racconta un episodio legato alla risposta. Storia vera o inventata? Votate a voce!',
        'The star tells a story about their answer. True or made up? Vote out loud!',
    ]
}

const wildcards: Prompt[] = [
    [
        'Trasformate la risposta nel titolo di un film. Chi improvvisa il trailer?',
        'Turn the answer into a movie title. Who can improvise the trailer?',
    ],
    [
        'Come avrebbe risposto il protagonista cinque anni fa? Al tre, dite la vostra!',
        'How would the star have answered five years ago? Say your guesses on three!',
    ],
    [
        'Fate un brindisi alla scelta del protagonista. Deve fare rima!',
        'Make a toast to the star’s choice. It has to rhyme!',
    ],
]

// Same order for everyone, even across languages. No player data or extra game actions.
export function bonusDeck(lang: Language, game: Game, roundIndex: number, votes: Guess[]) {
    const { t } = locale(lang)
    const [a, b, c] = challenges[game]
    const cards = [a, twist(votes), b, wildcards[roundIndex % wildcards.length], c]
    return cards.map((_, i) => t(...cards[(roundIndex + i) % cards.length]))
}
