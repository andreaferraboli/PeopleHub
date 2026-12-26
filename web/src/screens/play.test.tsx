import { renderToStaticMarkup } from 'react-dom/server'
import { expect, it } from 'vitest'
import { preview, reduce } from '@/game/memory'
import { Choice, Waiting } from './Play'

it('keeps the protagonist’s answer covered while the group guesses', async () => {
    const view = await preview('it', 'questo_quello', 'protagonist', false)
    const html = renderToStaticMarkup(<Waiting view={view} send={() => {}} />)
    expect(html).toContain('Mostra la scelta')
    for (const option of view.cards[view.index].options) expect(html).not.toContain(option.label)
})

it('marks a reversible first pick without submitting a priority pair', async () => {
    const view = await preview('en', 'priorita', 'answer', false)
    const action = {
        type: 'vote',
        phase: 'answer',
        index: view.index,
        code: view.cards[view.index].options[0].code,
    } as const
    const first = reduce(view, action)
    const html = renderToStaticMarkup(<Choice view={first} send={() => {}} />)
    expect(html.match(/aria-pressed="true"/g)).toHaveLength(1)
    expect(html).toContain('Undo first pick')
    expect(first.round.answers[first.me]).toBeUndefined()
    expect(reduce(first, action).firstPick).toBeUndefined()
})
