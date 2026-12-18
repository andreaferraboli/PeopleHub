import { MotionConfig } from 'motion/react'
import { Director } from './components/Director'
import { TestPill } from './components/Stage'
import { screen, type ScreenProps } from './game/view'
import { Home, Identify, Issue, Lobby } from './screens/Entry'
import { Choice, Countdown, Waiting } from './screens/Play'
import { Podium, Ranking, Reveal } from './screens/Results'
import { Awards, Wrapped } from './screens/Wrapped'

const pages = {
    home: Home,
    names: Identify,
    custom: Identify,
    gender: Identify,
    lobby: Lobby,
    countdown: Countdown,
    answer: Choice,
    guess: Choice,
    waiting: Waiting,
    waitingGuess: Waiting,
    protagonist: Waiting,
    reveal: Reveal,
    ranking: Ranking,
    podium: Podium,
    wrapped: Wrapped,
    awards: Awards,
    expired: Issue,
    offline: Issue,
}

export function GameScreen(props: ScreenProps) {
    const name = screen(props.view)
    const Page = pages[name]
    return (
        <MotionConfig reducedMotion="user">
            <Page key={name + props.view.index} {...props} />
            <Director {...props} />
            <TestPill view={props.view} />
        </MotionConfig>
    )
}
