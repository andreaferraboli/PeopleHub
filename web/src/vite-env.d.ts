declare const __GROUP_RIVE__: string | null

interface Window {
    PeopleHubGroup?: {
        onReady(gameId: string, uid: string): void
        onEnded(gameId: string): void
        close(gameId: string): void
    }
}
