const API_BASE = (import.meta.env.VITE_API_BASE_URL?.replace(/\/$/, '') ?? '') + '/api/v1';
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

    const parsedMessage =
      (errorBody as { message?: string; error?: string; detail?: string } | null)?.message ||
      (errorBody as { error?: string } | null)?.error ||
      (errorBody as { detail?: string } | null)?.detail ||
      response.statusText ||
      (response.status === 429
        ? 'Daily AI generation limit reached. Please try again tomorrow.'
        : `Request failed with status ${response.status}`);

    throw new ApiError(response.status, parsedMessage, errorBody);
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

export interface MacroBreakdown {
  calories: number;
  proteinG: number;
  carbsG: number;
  fatsG: number;
}

export interface DashboardSummaryResponse {
  date: string;
  profileCompleted: boolean;
  target: MacroBreakdown;
  consumed: MacroBreakdown;
  remaining: MacroBreakdown;
  overflow: MacroBreakdown;
  isOverCalories: boolean;
}

export interface WeightEntryDto {
  id: string;
  weightKg: number;
  loggedAt: string;
}

export interface WeightHistoryResponse {
  startWeightKg: number | null;
  currentWeightKg: number | null;
  targetWeightKg: number | null;
  deltaKg: number | null;
  entries: WeightEntryDto[];
}

export interface LogWeightRequest {
  weightKg: number;
  recalculateMacros: boolean;
}

export interface LogWeightResponse {
  entry: WeightEntryDto;
  recalculated: boolean;
  updatedProfile: ProfileResponse | null;
}

export type StorageLocation = 'FRIDGE' | 'FREEZER' | 'PANTRY';

export type StorageState = 'RAW' | 'DRY' | 'COOKED';

export type BatchStatus = 'ACTIVE' | 'DEPLETED' | 'DISCARDED';

export interface InventoryBatchDto {
  batchId: string;
  ingredientId: string;
  canonicalName: string;
  storageLocation: StorageLocation;
  initialGrams: number;
  remainingGrams: number;
  purchaseDate: string;
  expectedExpiryDate: string;
  daysUntilExpiry: number;
  fifoPriorityOrder: number;
  status: BatchStatus;
}

export interface InventoryItemGroupDto {
  ingredientId: string;
  canonicalName: string;
  storageState: StorageState;
  storageLocation: StorageLocation;
  isHighProteinPerishable: boolean;
  dryToCookedFactor: number;
  dietaryTag: DietaryPreference;
  totalRemainingGrams: number;
  earliestExpiryDate: string;
  earliestDaysUntilExpiry: number;
  batches: InventoryBatchDto[];
}

export interface InventoryResponse {
  zones: Record<StorageLocation, InventoryItemGroupDto[]>;
  counts: Record<StorageLocation, number>;
  urgentExpiringBatches: InventoryBatchDto[];
}

export interface AddInventoryBatchRequest {
  ingredientId: string;
  grams: number;
  storageLocation?: StorageLocation;
  purchaseDate?: string;
  expectedExpiryDate?: string;
}

export interface IngredientCatalogItem {
  id: string;
  canonicalName: string;
  per100gMacros: MacroBreakdown;
  storageState: StorageState;
  defaultStorageLocation: StorageLocation;
  defaultShelfLifeDays: number;
  shelfLifeDaysByLocation?: Record<StorageLocation, number>;
  dryToCookedFactor: number;
  isHighProteinPerishable: boolean;
  dietaryTag: DietaryPreference;
  dietaryTags: DietaryPreference[];
}

export type MealSlot = 'BREAKFAST' | 'LUNCH' | 'DINNER' | 'POST_WORKOUT';

export interface MealIngredientLine {
  ingredientId: string;
  name: string;
  storedGramsToDeduct: number;
  displayGramsToWeigh: number;
  weighingMode: string;
  weighingInstruction?: 'WEIGH_RAW_DRY' | 'WEIGH_AFTER_SOAK_BOIL' | string;
  expectedCookedGrams?: number | null;
}

export interface CookingFatStep {
  fatName: string;
  grams: number;
}

export interface MealOptionDto {
  optionIndex: number;
  title: string;
  prepTimeMinutes: number;
  macros: MacroBreakdown;
  ingredients: MealIngredientLine[];
  untrackedFats: CookingFatStep[];
  cookingFats?: CookingFatStep[];
  cookingSteps: string[];
  usesExpiringItems: boolean;
  expiringIngredientsUsed: string[];
}

export interface ProteinStapleSuggestion {
  ingredientId: string;
  canonicalName: string;
  suggestedGrams: number;
  proteinPer100g: number;
  dietaryTag: DietaryPreference;
}

export interface MealGenerationResponse {
  sessionId: string;
  mealSlot: MealSlot;
  prioritizeExpiring: boolean;
  dietaryPreference: DietaryPreference;
  remainingBudget: MacroBreakdown;
  options: MealOptionDto[];
  shortfallProteinG?: number;
  shortfallCalories?: number;
  recommendedProteinStaples?: ProteinStapleSuggestion[];
  selectedOptionIndex?: number | null;
  rescueSideDish?: RescueSideDishDto | null;
}

export interface GenerateMealsRequest {
  mealSlot: MealSlot;
  prioritizeExpiring: boolean;
}

export interface RescueCheckRequest {
  selectedOptionIndex: number;
}

export interface RescueSideDishDto {
  title: string;
  prepTimeMinutes: number;
  macros: MacroBreakdown;
  ingredients: MealIngredientLine[];
  untrackedFats: CookingFatStep[];
  cookingSteps: string[];
}

export interface RescueCheckResponse {
  sessionId: string;
  selectedOptionIndex: number;
  rescueTriggered: boolean;
  leftoverIngredientName: string | null;
  leftoverGrams: number | null;
  sideDish: RescueSideDishDto | null;
}

export interface ConfirmMealRequest {
  sessionId: string;
  selectedOptionIndex: number;
  includeRescueSideDish: boolean;
  idempotencyKey?: string;
}

export interface BatchDeductionDto {
  batchId: string;
  deductedGrams: number;
  remainingGrams: number;
  batchStatus: BatchStatus;
}

export interface MealLogItemDto {
  id: string;
  ingredientId: string;
  ingredientName: string;
  gramsUsed: number;
  weighingMode: string;
  isRescueItem: boolean;
  batchDeductions?: BatchDeductionDto[];
}

export interface MissingIngredientDto {
  ingredientId: string;
  ingredientName: string;
  requiredGrams: number;
  availableGrams: number;
  deficitGrams: number;
}

export interface MealHistoryItemDto {
  id: string;
  mealSlot: MealSlot;
  title: string;
  rescueSideTitle: string | null;
  cookedAt: string;
  totalCalories: number;
  totalProteinG: number;
  totalCarbsG: number;
  totalFatsG: number;
  cookingSteps: string[];
  items: MealLogItemDto[];
  canCookAgain: boolean;
  missingIngredients: MissingIngredientDto[];
}

export interface MealLogDto {
  id: string;
  mealSlot: MealSlot;
  title: string;
  rescueSideTitle: string | null;
  totalCalories: number;
  totalProteinG: number;
  totalCarbsG: number;
  totalFatsG: number;
  cookedAt: string;
  items: MealLogItemDto[];
  macroSummary: MacroBreakdown;
}

export type GrocerySource =
  | 'DEPLETED'
  | 'DISCARDED'
  | 'MACRO_GAP_SUGGESTION'
  | 'MANUAL_BASIC';

export interface GroceryItemDto {
  id: string;
  ingredientId: string | null;
  itemName: string;
  suggestedGrams: number | null;
  source: GrocerySource;
  dietaryTag: DietaryPreference;
  isPurchased: boolean;
  createdAt: string;
  stockedToInventory?: boolean;
  stockedLocation?: StorageLocation | null;
  stockedGrams?: number | null;
  expectedExpiryDate?: string | null;
  defaultStorageLocation?: StorageLocation | null;
}

export interface AddGroceryItemRequest {
  ingredientId?: string | null;
  itemName: string;
  suggestedGrams?: number | null;
  source: GrocerySource;
  dietaryTag?: DietaryPreference;
}

export interface GroupedGroceryResponse {
  depleted: GroceryItemDto[];
  discarded: GroceryItemDto[];
  macroGapSuggestion: GroceryItemDto[];
  manualBasic: GroceryItemDto[];
  v2Platforms?: string[];
  remainingGenerations?: number | null;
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
  dashboard: {
    getSummary: () => apiRequest<DashboardSummaryResponse>('/dashboard/summary'),
  },
  weights: {
    getHistory: () => apiRequest<WeightHistoryResponse>('/weights'),
    log: (payload: LogWeightRequest) =>
      apiRequest<LogWeightResponse>('/weights', {
        method: 'POST',
        body: payload,
      }),
  },
  ingredients: {
    search: (query: string, dietary?: DietaryPreference) => {
      const params = new URLSearchParams({ q: query });
      if (dietary) params.set('dietary', dietary);
      return apiRequest<IngredientCatalogItem[]>(`/ingredients/search?${params.toString()}`);
    },
    getById: (id: string) => apiRequest<IngredientCatalogItem>(`/ingredients/${id}`),
    enrichWithAi: (name: string) =>
      apiRequest<IngredientCatalogItem>('/ingredients/ai-enrich', {
        method: 'POST',
        body: { name },
      }),
  },
  inventory: {
    getAll: () => apiRequest<InventoryResponse>('/inventory'),
    addBatch: (payload: AddInventoryBatchRequest) =>
      apiRequest<InventoryBatchDto>('/inventory/batches', {
        method: 'POST',
        body: payload,
      }),
    updateBatchGrams: (batchId: string, remainingGrams: number) =>
      apiRequest<InventoryBatchDto>(`/inventory/batches/${batchId}`, {
        method: 'PATCH',
        body: { remainingGrams },
      }),
    discardBatch: (batchId: string) =>
      apiRequest<InventoryBatchDto>(`/inventory/batches/${batchId}/discard`, {
        method: 'POST',
      }),
  },
  meals: {
    generate: (payload: GenerateMealsRequest) =>
      apiRequest<MealGenerationResponse>('/meals/generate', {
        method: 'POST',
        body: payload,
      }),
    getActiveSession: async (): Promise<MealGenerationResponse | null> => {
      const response = await apiRequest<MealGenerationResponse | undefined>('/meals/sessions/active');
      return response ?? null;
    },
    discardActiveSession: () =>
      apiRequest<void>('/meals/sessions/active', {
        method: 'DELETE',
      }),
    checkRescue: (sessionId: string, selectedOptionIndex: number) =>
      apiRequest<RescueCheckResponse>(`/meals/${sessionId}/rescue-check`, {
        method: 'POST',
        body: { selectedOptionIndex } satisfies RescueCheckRequest,
      }),
    confirm: (payload: ConfirmMealRequest, idempotencyKey: string) =>
      apiRequest<MealLogDto>('/meals/confirm', {
        method: 'POST',
        body: payload,
        idempotencyKey,
      }),
    getHistory: () => apiRequest<MealHistoryItemDto[]>('/meals/history'),
    prepareCookAgain: (mealLogId: string) =>
      apiRequest<MealGenerationResponse>(`/meals/history/${mealLogId}/prepare`, {
        method: 'POST',
      }),
  },
  grocery: {
    list: () => apiRequest<GroupedGroceryResponse>('/grocery'),
    generateAi: () =>
      apiRequest<GroupedGroceryResponse>('/grocery/generate-ai', {
        method: 'POST',
      }),
    add: (item: AddGroceryItemRequest) =>
      apiRequest<GroceryItemDto>('/grocery', {
        method: 'POST',
        body: item,
      }),
    addBatch: (items: AddGroceryItemRequest[]) =>
      apiRequest<GroceryItemDto[]>('/grocery', {
        method: 'POST',
        body: { items },
      }),
    toggle: (id: string) =>
      apiRequest<GroceryItemDto>(`/grocery/${id}/toggle`, {
        method: 'PATCH',
      }),
    remove: (id: string) =>
      apiRequest<void>(`/grocery/${id}`, {
        method: 'DELETE',
      }),
    clearPurchased: () =>
      apiRequest<void>('/grocery/purchased', {
        method: 'DELETE',
      }),
  },
};
