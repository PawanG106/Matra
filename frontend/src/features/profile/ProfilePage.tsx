import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { AlertTriangle, CheckCircle2 } from 'lucide-react';
import { apiClient } from '../../lib/api-client';
import { queryKeys } from '../../lib/query-keys';
import { BiometricsForm } from './BiometricsForm';

export function ProfilePage() {
  const [savedBanner, setSavedBanner] = useState(false);

  const profileQuery = useQuery({
    queryKey: queryKeys.profile.me,
    queryFn: apiClient.profile.get,
  });

  const profile = profileQuery.data;

  return (
    <div className="space-y-4">
      <section className="rounded-xl border border-border-subtle bg-surface p-card shadow-card">
        <div className="flex flex-wrap items-start justify-between gap-3">
          <div>
            <h1 className="text-2xl font-semibold text-ink-primary">Profile &amp; Goals</h1>
            <p className="mt-1 text-sm text-ink-secondary">
              Manage your biometrics, weight target, and strict dietary preference.
            </p>
          </div>
          {profile?.dietaryPreference && (
            <span className="inline-flex items-center rounded-pill border border-status-freshBorder bg-status-freshBg px-3 py-1 text-xs font-semibold text-status-freshText">
              Dietary Lock: {profile.dietaryPreference}
            </span>
          )}
        </div>
      </section>

      {profileQuery.isLoading ? (
        <section className="rounded-xl border border-border-subtle bg-surface p-card shadow-card">
          <p className="text-sm text-ink-muted">Loading your profile…</p>
        </section>
      ) : profileQuery.isError ? (
        <section className="rounded-xl border border-status-urgentBorder bg-status-urgentBg p-card shadow-card">
          <p className="text-sm text-status-urgentText">
            Unable to load your profile right now. Please refresh or try again later.
          </p>
        </section>
      ) : (
        <>
          {/* Computed Daily Macro Targets */}
          <section className="rounded-xl border border-border-subtle bg-surface p-card shadow-card">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <h2 className="text-base font-semibold text-ink-primary">Daily Macro Targets</h2>
              {profile?.updatedAt && (
                <span className="text-xs text-ink-muted">
                  Updated {new Date(profile.updatedAt).toLocaleDateString()}
                </span>
              )}
            </div>

            {profile?.profileCompleted ? (
              <div className="mt-4 grid grid-cols-2 gap-3 sm:grid-cols-4">
                <div className="rounded-lg border border-border-subtle bg-surface-muted p-3">
                  <div className="text-xs font-medium text-ink-muted">Calories</div>
                  <div className="tabular-nums mt-1 text-2xl font-semibold text-macro-calories">
                    {profile.dailyCalories !== undefined
                      ? profile.dailyCalories.toLocaleString()
                      : '—'}
                  </div>
                  <div className="mt-0.5 text-xs text-ink-muted">kcal / day</div>
                </div>

                <div className="rounded-lg border border-border-subtle bg-surface-muted p-3">
                  <div className="text-xs font-medium text-ink-muted">Protein</div>
                  <div className="tabular-nums mt-1 text-2xl font-semibold text-macro-protein">
                    {profile.dailyProteinG !== undefined ? `${profile.dailyProteinG}g` : '—'}
                  </div>
                  <div className="mt-0.5 text-xs text-ink-muted">grams / day</div>
                </div>

                <div className="rounded-lg border border-border-subtle bg-surface-muted p-3">
                  <div className="text-xs font-medium text-ink-muted">Carbs</div>
                  <div className="tabular-nums mt-1 text-2xl font-semibold text-macro-carbs">
                    {profile.dailyCarbsG !== undefined ? `${profile.dailyCarbsG}g` : '—'}
                  </div>
                  <div className="mt-0.5 text-xs text-ink-muted">grams / day</div>
                </div>

                <div className="rounded-lg border border-border-subtle bg-surface-muted p-3">
                  <div className="text-xs font-medium text-ink-muted">Fats</div>
                  <div className="tabular-nums mt-1 text-2xl font-semibold text-macro-fats">
                    {profile.dailyFatsG !== undefined ? `${profile.dailyFatsG}g` : '—'}
                  </div>
                  <div className="mt-0.5 text-xs text-ink-muted">grams / day</div>
                </div>
              </div>
            ) : (
              <p className="mt-2 text-sm text-ink-secondary">
                Complete your biometrics and weight goal below to compute your daily macro targets.
              </p>
            )}

            {profile?.rateWarning && (
              <div
                role="status"
                className="mt-4 flex items-start gap-2.5 rounded-lg bg-status-soonBg px-3.5 py-2.5 text-sm text-status-soonText"
              >
                <AlertTriangle className="mt-0.5 h-4 w-4 shrink-0" />
                <span>{profile.rateWarning}</span>
              </div>
            )}
          </section>

          {/* Biometrics & Goal Form */}
          <section className="rounded-xl border border-border-subtle bg-surface p-card shadow-card">
            <h2 className="text-base font-semibold text-ink-primary">Biometrics &amp; Weight Goal</h2>
            <p className="mt-1 text-sm text-ink-secondary">
              Changes recalculate your daily calorie and macro targets immediately.
            </p>

            {savedBanner && (
              <div
                role="status"
                className="mt-4 flex items-center gap-2 rounded-lg border border-status-freshBorder bg-status-freshBg px-3.5 py-2.5 text-sm text-status-freshText"
              >
                <CheckCircle2 className="h-4 w-4 shrink-0" />
                <span>Profile and daily macro targets updated.</span>
              </div>
            )}

            <div className="mt-5">
              <BiometricsForm
                initialValues={profile}
                submitLabel="Save Changes"
                onSuccess={() => setSavedBanner(true)}
              />
            </div>
          </section>
        </>
      )}
    </div>
  );
}
