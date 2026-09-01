export const queryKeys = {
  health: ['health'] as const,
  profile: {
    me: ['profile', 'me'] as const,
  },
  dashboard: {
    macros: (date: string) => ['dashboard', 'macros', date] as const,
    weights: ['dashboard', 'weights'] as const,
  },
  inventory: {
    all: ['inventory'] as const,
  },
  grocery: {
    list: ['grocery'] as const,
  },
  history: {
    all: ['history'] as const,
  },
};
