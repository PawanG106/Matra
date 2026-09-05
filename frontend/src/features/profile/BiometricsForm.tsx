import { useEffect, useMemo, useState, type FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { AlertTriangle, Leaf } from 'lucide-react';
import {
  apiClient,
  ApiError,
  type ActivityLevel,
  type DietaryPreference,
  type Gender,
  type ProfileResponse,
  type UpsertProfileRequest,
} from '../../lib/api-client';
import { queryKeys } from '../../lib/query-keys';

interface BiometricsFormProps {
  initialValues?: Partial<ProfileResponse>;
  submitLabel?: string;
  onSuccess?: (profile: ProfileResponse) => void;
}

interface FormState {
  currentWeightKg: string;
  heightCm: string;
  age: string;
  gender: Gender | '';
  activityLevel: ActivityLevel | '';
  targetWeightKg: string;
  targetWeeks: string;
  dietaryPreference: DietaryPreference | '';
}

type FieldErrors = Partial<Record<keyof FormState, string>>;

const GENDER_OPTIONS: Array<{ value: Gender; label: string }> = [
  { value: 'FEMALE', label: 'Female' },
  { value: 'MALE', label: 'Male' },
  { value: 'OTHER', label: 'Other' },
];

const ACTIVITY_OPTIONS: Array<{ value: ActivityLevel; label: string; description: string }> = [
  { value: 'SEDENTARY', label: 'Sedentary', description: 'Little or no exercise' },
  { value: 'LIGHT', label: 'Light', description: 'Light exercise 1–3 days/week' },
  { value: 'MODERATE', label: 'Moderate', description: 'Moderate exercise 3–5 days/week' },
  { value: 'ACTIVE', label: 'Active', description: 'Hard exercise 6–7 days/week' },
  { value: 'VERY_ACTIVE', label: 'Very Active', description: 'Physical job or twice-daily training' },
];

const DIETARY_OPTIONS: Array<{
  value: DietaryPreference;
  label: string;
  description: string;
}> = [
  { value: 'VEG', label: 'Vegetarian', description: 'Plant-based with dairy & eggs' },
  { value: 'NON_VEG', label: 'Non-Veg', description: 'Includes meat, poultry & seafood' },
  { value: 'VEGAN', label: 'Vegan', description: '100% plant-based, no animal products' },
];

function toFormState(initial?: Partial<ProfileResponse>): FormState {
  return {
    currentWeightKg: initial?.currentWeightKg !== undefined ? String(initial.currentWeightKg) : '',
    heightCm: initial?.heightCm !== undefined ? String(initial.heightCm) : '',
    age: initial?.age !== undefined ? String(initial.age) : '',
    gender: initial?.gender ?? '',
    activityLevel: initial?.activityLevel ?? 'MODERATE',
    targetWeightKg: initial?.targetWeightKg !== undefined ? String(initial.targetWeightKg) : '',
    targetWeeks: initial?.targetWeeks !== undefined ? String(initial.targetWeeks) : '12',
    dietaryPreference: initial?.dietaryPreference ?? '',
  };
}

function validateForm(state: FormState): { errors: FieldErrors; payload?: UpsertProfileRequest } {
  const errors: FieldErrors = {};

  const currentWeightKg = Number(state.currentWeightKg);
  if (!state.currentWeightKg.trim() || !Number.isFinite(currentWeightKg)) {
    errors.currentWeightKg = 'Enter your current weight in kg.';
  } else if (currentWeightKg < 25 || currentWeightKg > 300) {
    errors.currentWeightKg = 'Current weight must be between 25 and 300 kg.';
  }

  const heightCm = Number(state.heightCm);
  if (!state.heightCm.trim() || !Number.isFinite(heightCm)) {
    errors.heightCm = 'Enter your height in cm.';
  } else if (heightCm < 100 || heightCm > 250) {
    errors.heightCm = 'Height must be between 100 and 250 cm.';
  }

  const age = Number(state.age);
  if (!state.age.trim() || !Number.isFinite(age) || !Number.isInteger(age)) {
    errors.age = 'Enter your age in whole years.';
  } else if (age < 13 || age > 120) {
    errors.age = 'Age must be between 13 and 120 years.';
  }

  if (!state.gender) {
    errors.gender = 'Select a gender option.';
  }

  if (!state.activityLevel) {
    errors.activityLevel = 'Select your activity level.';
  }

  const targetWeightKg = Number(state.targetWeightKg);
  if (!state.targetWeightKg.trim() || !Number.isFinite(targetWeightKg)) {
    errors.targetWeightKg = 'Enter your target weight in kg.';
  } else if (targetWeightKg < 25 || targetWeightKg > 300) {
    errors.targetWeightKg = 'Target weight must be between 25 and 300 kg.';
  }

  const targetWeeks = Number(state.targetWeeks);
  if (!state.targetWeeks.trim() || !Number.isFinite(targetWeeks) || !Number.isInteger(targetWeeks)) {
    errors.targetWeeks = 'Enter a whole number of weeks.';
  } else if (targetWeeks < 1 || targetWeeks > 156) {
    errors.targetWeeks = 'Timeline must be between 1 and 156 weeks.';
  }

  if (!state.dietaryPreference) {
    errors.dietaryPreference = 'Select your strict dietary preference.';
  }

  if (Object.keys(errors).length > 0) {
    return { errors };
  }

  return {
    errors: {},
    payload: {
      currentWeightKg,
      heightCm,
      age,
      gender: state.gender as Gender,
      activityLevel: state.activityLevel as ActivityLevel,
      targetWeightKg,
      targetWeeks,
      dietaryPreference: state.dietaryPreference as DietaryPreference,
    },
  };
}

export function BiometricsForm({
  initialValues,
  submitLabel = 'Save Profile & Targets',
  onSuccess,
}: BiometricsFormProps) {
  const queryClient = useQueryClient();
  const [form, setForm] = useState<FormState>(() => toFormState(initialValues));
  const [fieldErrors, setFieldErrors] = useState<FieldErrors>({});
  const [submitError, setSubmitError] = useState<string | null>(null);

  useEffect(() => {
    if (initialValues) {
      setForm(toFormState(initialValues));
    }
  }, [
    initialValues?.currentWeightKg,
    initialValues?.heightCm,
    initialValues?.age,
    initialValues?.gender,
    initialValues?.activityLevel,
    initialValues?.targetWeightKg,
    initialValues?.targetWeeks,
    initialValues?.dietaryPreference,
  ]);

  const mutation = useMutation({
    mutationFn: (payload: UpsertProfileRequest) => apiClient.profile.update(payload),
    onSuccess: async (updatedProfile) => {
      await queryClient.invalidateQueries({ queryKey: queryKeys.profile.me });
      onSuccess?.(updatedProfile);
    },
    onError: (err) => {
      if (err instanceof ApiError) {
        setSubmitError(err.message || 'Unable to save profile. Please check your inputs.');
      } else {
        setSubmitError('Unable to reach the server. Please try again.');
      }
    },
  });

  const ratePreview = useMemo(() => {
    const current = Number(form.currentWeightKg);
    const target = Number(form.targetWeightKg);
    const weeks = Number(form.targetWeeks);

    if (
      !form.currentWeightKg.trim() ||
      !form.targetWeightKg.trim() ||
      !form.targetWeeks.trim() ||
      !Number.isFinite(current) ||
      !Number.isFinite(target) ||
      !Number.isFinite(weeks) ||
      weeks <= 0
    ) {
      return null;
    }

    const deltaKg = target - current;
    const weeklyChangeKg = deltaKg / weeks;
    const isLossExceeding = weeklyChangeKg < -1.0;
    const isGainExceeding = weeklyChangeKg > 0.75;

    return {
      weeklyChangeKg,
      isUnsafe: isLossExceeding || isGainExceeding,
      warningText: isLossExceeding
        ? 'Projected weight loss exceeds the safe guideline of 1.0 kg/week. Consider extending your timeline or adjusting your target.'
        : isGainExceeding
          ? 'Projected weight gain exceeds the safe guideline of 0.75 kg/week. Consider extending your timeline to minimize excess fat gain.'
          : null,
    };
  }, [form.currentWeightKg, form.targetWeightKg, form.targetWeeks]);

  function updateField<K extends keyof FormState>(key: K, value: FormState[K]) {
    setForm((prev) => ({ ...prev, [key]: value }));
    if (fieldErrors[key]) {
      setFieldErrors((prev) => {
        const next = { ...prev };
        delete next[key];
        return next;
      });
    }
    if (submitError) {
      setSubmitError(null);
    }
  }

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setSubmitError(null);

    const { errors, payload } = validateForm(form);
    if (!payload) {
      setFieldErrors(errors);
      return;
    }

    setFieldErrors({});
    mutation.mutate(payload);
  }

  const inputClassName =
    'mt-1.5 w-full rounded-md border border-border-subtle bg-surface-elevated px-3 py-2 text-sm text-ink-primary placeholder:text-ink-muted focus:border-border-focus focus:outline-none focus:ring-1 focus:ring-border-focus disabled:cursor-not-allowed disabled:opacity-60';

  return (
    <form onSubmit={handleSubmit} className="space-y-5" noValidate>
      {submitError && (
        <div
          role="alert"
          className="rounded-md border border-status-urgentBorder bg-status-urgentBg px-3 py-2 text-sm text-status-urgentText"
        >
          {submitError}
        </div>
      )}

      {/* Strict Dietary Lock Selector */}
      <div>
        <div className="flex items-center justify-between">
          <span className="text-sm font-medium text-ink-primary">
            Strict Dietary Preference
          </span>
          <span className="inline-flex items-center gap-1 text-xs text-ink-muted">
            <Leaf className="h-3.5 w-3.5 text-brand-primary" />
            Enforced across all recipes
          </span>
        </div>

        <div
          role="radiogroup"
          aria-label="Strict Dietary Preference"
          className="mt-2 grid gap-2.5 sm:grid-cols-3"
        >
          {DIETARY_OPTIONS.map((option) => {
            const selected = form.dietaryPreference === option.value;
            return (
              <button
                key={option.value}
                type="button"
                role="radio"
                aria-checked={selected}
                disabled={mutation.isPending}
                onClick={() => updateField('dietaryPreference', option.value)}
                className={`rounded-lg border p-3 text-left transition-colors ${
                  selected
                    ? 'border-brand-border bg-brand-tint text-ink-primary'
                    : 'border-border-subtle bg-surface-elevated text-ink-secondary hover:bg-surface-muted'
                }`}
              >
                <div className="flex items-center justify-between gap-2">
                  <span className="text-sm font-semibold text-ink-primary">{option.label}</span>
                  <span
                    className={`rounded-pill px-2 py-0.5 text-[11px] font-semibold ${
                      selected
                        ? 'border border-status-freshBorder bg-status-freshBg text-status-freshText'
                        : 'bg-surface-chip text-ink-muted'
                    }`}
                  >
                    {option.value}
                  </span>
                </div>
                <p className="mt-1 text-xs text-ink-muted">{option.description}</p>
              </button>
            );
          })}
        </div>
        {fieldErrors.dietaryPreference && (
          <p className="mt-1.5 text-xs text-status-urgentText">{fieldErrors.dietaryPreference}</p>
        )}
      </div>

      {/* Biometrics Grid */}
      <div className="grid gap-4 sm:grid-cols-3">
        <div>
          <label htmlFor="profile-weight" className="block text-sm font-medium text-ink-primary">
            Current Weight (kg)
          </label>
          <input
            id="profile-weight"
            type="number"
            step="0.1"
            min={25}
            max={300}
            value={form.currentWeightKg}
            onChange={(e) => updateField('currentWeightKg', e.target.value)}
            placeholder="e.g. 72.5"
            disabled={mutation.isPending}
            className={`${inputClassName} tabular-nums`}
          />
          {fieldErrors.currentWeightKg && (
            <p className="mt-1 text-xs text-status-urgentText">{fieldErrors.currentWeightKg}</p>
          )}
        </div>

        <div>
          <label htmlFor="profile-height" className="block text-sm font-medium text-ink-primary">
            Height (cm)
          </label>
          <input
            id="profile-height"
            type="number"
            step="0.5"
            min={100}
            max={250}
            value={form.heightCm}
            onChange={(e) => updateField('heightCm', e.target.value)}
            placeholder="e.g. 175"
            disabled={mutation.isPending}
            className={`${inputClassName} tabular-nums`}
          />
          {fieldErrors.heightCm && (
            <p className="mt-1 text-xs text-status-urgentText">{fieldErrors.heightCm}</p>
          )}
        </div>

        <div>
          <label htmlFor="profile-age" className="block text-sm font-medium text-ink-primary">
            Age (years)
          </label>
          <input
            id="profile-age"
            type="number"
            step="1"
            min={13}
            max={120}
            value={form.age}
            onChange={(e) => updateField('age', e.target.value)}
            placeholder="e.g. 28"
            disabled={mutation.isPending}
            className={`${inputClassName} tabular-nums`}
          />
          {fieldErrors.age && (
            <p className="mt-1 text-xs text-status-urgentText">{fieldErrors.age}</p>
          )}
        </div>
      </div>

      {/* Gender & Activity Level */}
      <div className="grid gap-4 sm:grid-cols-2">
        <div>
          <label htmlFor="profile-gender" className="block text-sm font-medium text-ink-primary">
            Gender
          </label>
          <select
            id="profile-gender"
            value={form.gender}
            onChange={(e) => updateField('gender', e.target.value as Gender | '')}
            disabled={mutation.isPending}
            className={inputClassName}
          >
            <option value="">Select gender…</option>
            {GENDER_OPTIONS.map((opt) => (
              <option key={opt.value} value={opt.value}>
                {opt.label}
              </option>
            ))}
          </select>
          {fieldErrors.gender && (
            <p className="mt-1 text-xs text-status-urgentText">{fieldErrors.gender}</p>
          )}
        </div>

        <div>
          <label htmlFor="profile-activity" className="block text-sm font-medium text-ink-primary">
            Activity Level
          </label>
          <select
            id="profile-activity"
            value={form.activityLevel}
            onChange={(e) => updateField('activityLevel', e.target.value as ActivityLevel | '')}
            disabled={mutation.isPending}
            className={inputClassName}
          >
            <option value="">Select activity level…</option>
            {ACTIVITY_OPTIONS.map((opt) => (
              <option key={opt.value} value={opt.value}>
                {opt.label} — {opt.description}
              </option>
            ))}
          </select>
          {fieldErrors.activityLevel && (
            <p className="mt-1 text-xs text-status-urgentText">{fieldErrors.activityLevel}</p>
          )}
        </div>
      </div>

      {/* Target Weight & Timeline */}
      <div className="grid gap-4 sm:grid-cols-2">
        <div>
          <label
            htmlFor="profile-target-weight"
            className="block text-sm font-medium text-ink-primary"
          >
            Target Weight (kg)
          </label>
          <input
            id="profile-target-weight"
            type="number"
            step="0.1"
            min={25}
            max={300}
            value={form.targetWeightKg}
            onChange={(e) => updateField('targetWeightKg', e.target.value)}
            placeholder="e.g. 68.0"
            disabled={mutation.isPending}
            className={`${inputClassName} tabular-nums`}
          />
          {fieldErrors.targetWeightKg && (
            <p className="mt-1 text-xs text-status-urgentText">{fieldErrors.targetWeightKg}</p>
          )}
        </div>

        <div>
          <label
            htmlFor="profile-target-weeks"
            className="block text-sm font-medium text-ink-primary"
          >
            Target Timeline (weeks)
          </label>
          <input
            id="profile-target-weeks"
            type="number"
            step="1"
            min={1}
            max={156}
            value={form.targetWeeks}
            onChange={(e) => updateField('targetWeeks', e.target.value)}
            placeholder="e.g. 12"
            disabled={mutation.isPending}
            className={`${inputClassName} tabular-nums`}
          />
          {fieldErrors.targetWeeks && (
            <p className="mt-1 text-xs text-status-urgentText">{fieldErrors.targetWeeks}</p>
          )}
        </div>
      </div>

      {/* Live Projected Weekly Change Preview */}
      {ratePreview && (
        <div className="space-y-2.5">
          <div className="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-border-subtle bg-surface-muted px-3.5 py-2.5 text-sm">
            <span className="text-ink-secondary">Projected weekly change</span>
            <span className="tabular-nums font-semibold text-ink-primary">
              {ratePreview.weeklyChangeKg > 0 ? '+' : ''}
              {ratePreview.weeklyChangeKg.toFixed(2)} kg/week
            </span>
          </div>

          {ratePreview.isUnsafe && ratePreview.warningText && (
            <div
              role="status"
              className="flex items-start gap-2.5 rounded-lg bg-status-soonBg px-3.5 py-2.5 text-sm text-status-soonText"
            >
              <AlertTriangle className="mt-0.5 h-4 w-4 shrink-0" />
              <span>{ratePreview.warningText}</span>
            </div>
          )}
        </div>
      )}

      <div className="flex justify-end pt-1">
        <button
          type="submit"
          disabled={mutation.isPending}
          className="w-full rounded-md bg-brand-primary px-5 py-2.5 text-sm font-medium text-ink-onBrand transition-colors hover:bg-brand-hover disabled:cursor-not-allowed disabled:opacity-60 sm:w-auto"
        >
          {mutation.isPending ? 'Saving…' : submitLabel}
        </button>
      </div>
    </form>
  );
}
