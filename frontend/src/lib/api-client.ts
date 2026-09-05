const API_BASE = '/api/v1';
const TOKEN_STORAGE_KEY = 'matra_token';

type UnauthorizedHandler = () => void;
let unauthorizedHandler: UnauthorizedHandler | null = null;

export function setUnauthorizedHandler(handler: UnauthorizedHandler | null): void {
  unauthorizedHandler = handler;
}

export class ApiError extends Error {
  constructor(
    public readonly status: number,
    message: string,
    public readonly body?: unknown,
  ) {
    super(message);
    this.name = 'ApiError';
  }
}

export function getAuthToken(): string | null {
  return localStorage.getItem(TOKEN_STORAGE_KEY);
}

export function setAuthToken(token: string | null): void {
  if (token) {
    localStorage.setItem(TOKEN_STORAGE_KEY, token);
  } else {
    localStorage.removeItem(TOKEN_STORAGE_KEY);
  }
}

interface RequestOptions extends Omit<RequestInit, 'body'> {
  body?: unknown;
  idempotencyKey?: string;
}

export async function apiRequest<T>(path: string, options: RequestOptions = {}): Promise<T> {
  const { body, idempotencyKey, headers, ...rest } = options;

  const mergedHeaders = new Headers(headers);
  if (body !== undefined && !mergedHeaders.has('Content-Type')) {
    mergedHeaders.set('Content-Type', 'application/json');
  }

  const token = getAuthToken();
  if (token && !mergedHeaders.has('Authorization')) {
    mergedHeaders.set('Authorization', `Bearer ${token}`);
  }

  if (idempotencyKey) {
    mergedHeaders.set('Idempotency-Key', idempotencyKey);
  }

  const response = await fetch(`${API_BASE}${path}`, {
    ...rest,
    headers: mergedHeaders,
    body: body !== undefined ? JSON.stringify(body) : undefined,
  });

  if (!response.ok) {
    const errorBody = await response.json().catch(() => null);
    const isCredentialEndpoint =
      path.startsWith('/auth/login') || path.startsWith('/auth/register');

    if (response.status === 401 && !isCredentialEndpoint) {
      setAuthToken(null);
      unauthorizedHandler?.();
    }

    throw new ApiError(
      response.status,
      (errorBody as { message?: string } | null)?.message ?? response.statusText,
      errorBody,
    );
  }

  if (response.status === 204) {
    return undefined as T;
  }

  return (await response.json()) as T;
}

export interface HealthResponse {
  status: string;
  postgres: string;
  redis: string;
}

export interface AuthUser {
  id: string;
  email: string;
}

export interface AuthResponse {
  token: string;
  user: AuthUser;
}

export interface AuthCredentials {
  email: string;
  password: string;
}

export type Gender = 'MALE' | 'FEMALE' | 'OTHER';

export type ActivityLevel = 'SEDENTARY' | 'LIGHT' | 'MODERATE' | 'ACTIVE' | 'VERY_ACTIVE';

export type DietaryPreference = 'VEG' | 'NON_VEG' | 'VEGAN';

export interface ProfileResponse {
  profileCompleted: boolean;
  currentWeightKg?: number;
  heightCm?: number;
  age?: number;
  gender?: Gender;
  activityLevel?: ActivityLevel;
  targetWeightKg?: number;
  targetWeeks?: number;
  dietaryPreference?: DietaryPreference;
  dailyCalories?: number;
  dailyProteinG?: number;
  dailyCarbsG?: number;
  dailyFatsG?: number;
  rateWarning?: string | null;
  updatedAt?: string;
}

export interface UpsertProfileRequest {
  currentWeightKg: number;
  heightCm: number;
  age: number;
  gender: Gender;
  activityLevel: ActivityLevel;
  targetWeightKg: number;
  targetWeeks: number;
  dietaryPreference: DietaryPreference;
}

export const apiClient = {
  getHealth: () => apiRequest<HealthResponse>('/health'),
  auth: {
    register: (payload: AuthCredentials) =>
      apiRequest<AuthResponse>('/auth/register', {
        method: 'POST',
        body: payload,
      }),
    login: (payload: AuthCredentials) =>
      apiRequest<AuthResponse>('/auth/login', {
        method: 'POST',
        body: payload,
      }),
    me: () => apiRequest<AuthUser>('/auth/me'),
  },
  profile: {
    get: () => apiRequest<ProfileResponse>('/profile'),
    update: (payload: UpsertProfileRequest) =>
      apiRequest<ProfileResponse>('/profile', {
        method: 'PUT',
        body: payload,
      }),
  },
};
