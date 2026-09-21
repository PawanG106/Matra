import type { MealGenerationResponse, MealSlot } from '../../lib/api-client';

const SESSION_KEY_PREFIX = 'matra_meal_session_';
const LATEST_SESSION_KEY = 'matra_latest_meal_session_id';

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
    sessionStorage.setItem(`${SESSION_KEY_PREFIX}${session.sessionId}`, JSON.stringify(session));
    sessionStorage.setItem(LATEST_SESSION_KEY, session.sessionId);
  } catch {
    // Ignore storage quota or private-browsing failures; router state still carries the session.
  }
}

export function loadMealSession(sessionId?: string | null): MealGenerationResponse | null {
  try {
    const targetId = sessionId ?? sessionStorage.getItem(LATEST_SESSION_KEY);
    if (!targetId) {
      return null;
    }

    const raw = sessionStorage.getItem(`${SESSION_KEY_PREFIX}${targetId}`);
    if (!raw) {
      return null;
    }

    const parsed = JSON.parse(raw) as Partial<MealGenerationResponse>;
    if (!parsed || typeof parsed.sessionId !== 'string' || !Array.isArray(parsed.options)) {
      return null;
    }

    return parsed as MealGenerationResponse;
  } catch {
    return null;
  }
}

export function clearMealSession(sessionId?: string | null): void {
  try {
    const latestId = sessionStorage.getItem(LATEST_SESSION_KEY);
    const targetId = sessionId ?? latestId;
    if (targetId) {
      sessionStorage.removeItem(`${SESSION_KEY_PREFIX}${targetId}`);
    }
    if (!sessionId || latestId === sessionId) {
      sessionStorage.removeItem(LATEST_SESSION_KEY);
    }
  } catch {
    // Ignore storage access errors in restricted browsing contexts.
  }
}
