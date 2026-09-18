import type {
  MacroBreakdown,
  MealIngredientLine,
  RescueSideDishDto,
} from '../../lib/api-client';

export function formatGrams(grams: number): string {
  if (Number.isInteger(grams)) {
    return `${grams}g`;
  }
  return `${Number(grams.toFixed(1))}g`;
}

export function formatMacroValue(value: number): string {
  return Math.round(value).toLocaleString();
}

export function isSoakOrBoilWeighing(ingredient: MealIngredientLine): boolean {
  if (ingredient.weighingInstruction === 'WEIGH_AFTER_SOAK_BOIL') {
    return true;
  }
  const normalized = ingredient.weighingMode.trim().toUpperCase();
  return (
    normalized === 'COOKED' ||
    normalized === 'SOAKED' ||
    normalized === 'BOILED' ||
    normalized === 'AFTER_SOAK_OR_BOIL' ||
    normalized === 'WEIGH_AFTER_SOAK_OR_BOIL' ||
    normalized === 'WEIGH_AFTER_SOAK_BOIL'
  );
}

export function getScaleReadyBadge(ingredient: MealIngredientLine): {
  label: string;
  isSoakBoil: boolean;
} {
  if (isSoakOrBoilWeighing(ingredient)) {
    const cookedGrams = ingredient.expectedCookedGrams ?? ingredient.displayGramsToWeigh;
    return {
      label: `Weigh after soaking/boiling (~${formatGrams(cookedGrams)} cooked)`,
      isSoakBoil: true,
    };
  }

  if (ingredient.expectedCookedGrams != null && ingredient.expectedCookedGrams > 0) {
    return {
      label: `Weigh raw/dry before prep (~${formatGrams(ingredient.expectedCookedGrams)} cooked)`,
      isSoakBoil: false,
    };
  }

  return {
    label: 'Weigh raw/dry before prep',
    isSoakBoil: false,
  };
}

export function combineMacros(
  primary: MacroBreakdown,
  sideDish?: RescueSideDishDto | null,
): MacroBreakdown {
  if (!sideDish) {
    return primary;
  }

  return {
    calories: primary.calories + sideDish.macros.calories,
    proteinG: primary.proteinG + sideDish.macros.proteinG,
    carbsG: primary.carbsG + sideDish.macros.carbsG,
    fatsG: primary.fatsG + sideDish.macros.fatsG,
  };
}
