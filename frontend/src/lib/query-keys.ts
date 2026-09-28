export const queryKeys = {
  health: ['health'] as const,
  profile: {
    me: ['profile', 'me'] as const,
  },
  dashboard: {
    all: ['dashboard'] as const,
    summary: ['dashboard', 'summary'] as const,
    macros: (date: string) => ['dashboard', 'macros', date] as const,
    weights: ['dashboard', 'weights'] as const,
  },
  inventory: {
    all: ['inventory'] as const,
  },
  ingredients: {
    all: ['ingredients'] as const,
    search: (query: string, dietary?: string) =>
      ['ingredients', 'search', query.trim().toLowerCase(), dietary ?? 'AUTO'] as const,
    detail: (id: string) => ['ingredients', 'detail', id] as const,
  },
  grocery: {
    all: ['grocery'] as const,
    list: ['grocery'] as const,
  },
  meals: {
    all: ['meals'] as const,
    activeSession: ['meals', 'active-session'] as const,
    history: ['meals', 'history'] as const,
    session: (sessionId: string) => ['meals', 'session', sessionId] as const,
  },
  history: {
    all: ['history'] as const,
  },
};
