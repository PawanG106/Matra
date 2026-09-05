import { ChefHat } from 'lucide-react';
import { BiometricsForm } from './BiometricsForm';

export function OnboardingModal() {
  return (
    <div
      role="dialog"
      aria-modal="true"
      aria-labelledby="onboarding-modal-title"
      className="fixed inset-0 z-50 flex items-center justify-center overflow-y-auto bg-ink-primary/40 p-4 backdrop-blur-[1px]"
    >
      <div className="my-auto w-full max-w-2xl rounded-xl border border-border-subtle bg-surface p-card shadow-drawer">
        <div className="flex items-start gap-3 border-b border-border-subtle pb-4">
          <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-md bg-brand-primary text-ink-onBrand">
            <ChefHat className="h-5 w-5" />
          </div>
          <div>
            <h2
              id="onboarding-modal-title"
              className="text-lg font-semibold tracking-tight text-ink-primary"
            >
              Complete Your Kitchen &amp; Macro Setup
            </h2>
            <p className="mt-1 text-sm text-ink-secondary">
              Set your biometrics, weight goal, and strict dietary lock so Matra can calculate your
              daily macro targets and filter every recipe to your diet.
            </p>
          </div>
        </div>

        <div className="mt-5">
          <BiometricsForm submitLabel="Complete Setup & Calculate Targets" />
        </div>
      </div>
    </div>
  );
}
