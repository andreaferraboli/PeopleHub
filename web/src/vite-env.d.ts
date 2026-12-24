interface Window {
    PeopleHubGroup?: {
        getIllustrationStyle?(): string
        onReady(gameId: string, uid: string): void
        onEnded(gameId: string): void
        close(gameId: string): void
        rematch?(gameId: string): void
    }
}
