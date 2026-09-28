import type { MealGenerationResponse, MealSlot } from '../../lib/api-client';

const SESSION_KEY_PREFIX = 'matra_meal_session_';
const LATEST_SESSION_KEY = 'matra_latest_meal_session_id';
const SESSION_TTL_MS = 30 * 60 * 1000; // 30 minutes

interface StoredMealSession {
  session: MealGenerationResponse;
  expiresAt: number;
}

export const MEAL_SLOT_OPTIONS: ReadonlyArray<{ value: MealSlot; label: string }> = [
  { value: 'BREAKFAST', label: 'Breakfast' },
  { value: 'LUNCH', label: 'Lunch' },
  { value: 'DINNER', label: 'Dinner' },
  { value: 'POST_WORKOUT', label: 'Post-Workout' },
];

export function formatMealSlotLabel(slot: MealSlot): string {
  return MEAL_SLOT_OPTIONS.find((item) => item.value === slot)?.label ?? slot;
}

export function saveMealSession(session: MealGenerationResponse): void {
  try {
    const previousLatestId = localStorage.getItem(LATEST_SESSION_KEY);
    if (previousLatestId && previousLatestId !== session.sessionId) {
      localStorage.removeItem(`${SESSION_KEY_PREFIX}${previousLatestId}`);
    }

    const payload: StoredMealSession = {
      session,
      expiresAt: Date.now() + SESSION_TTL_MS,
    };

    localStorage.setItem(`${SESSION_KEY_PREFIX}${session.sessionId}`, JSON.stringify(payload));
    localStorage.setItem(LATEST_SESSION_KEY, session.sessionId);
  } catch {
    // Ignore storage quota or private-browsing failures; router state still carries the session.
  }
}

export function loadMealSession(sessionId?: string | null): MealGenerationResponse | null {
  try {
    const targetId = sessionId ?? localStorage.getItem(LATEST_SESSION_KEY);
    if (!targetId) {
      return null;
    }

    const raw = localStorage.getItem(`${SESSION_KEY_PREFIX}${targetId}`);
    if (!raw) {
      return null;
    }

    const parsed = JSON.parse(raw) as Partial<StoredMealSession>;
    if (
      !parsed ||
      typeof parsed.expiresAt !== 'number' ||
      !parsed.session ||
      typeof parsed.session.sessionId !== 'string' ||
      !Array.isArray(parsed.session.options)
    ) {
      clearMealSession(targetId);
      return null;
    }

    if (Date.now() >= parsed.expiresAt) {
      clearMealSession(targetId);
      return null;
    }

    return parsed.session;
  } catch {
    return null;
  }
}

export function clearMealSession(sessionId?: string | null): void {
  try {
    const latestId = localStorage.getItem(LATEST_SESSION_KEY);
    const targetId = sessionId ?? latestId;
    if (targetId) {
      localStorage.removeItem(`${SESSION_KEY_PREFIX}${targetId}`);
    }
    if (!sessionId || latestId === sessionId) {
      localStorage.removeItem(LATEST_SESSION_KEY);
    }
  } catch {
    // Ignore storage access errors in restricted browsing contexts.
  }
}
