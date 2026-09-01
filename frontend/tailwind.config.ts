import type { Config } from 'tailwindcss';

const config: Config = {
  content: ['./index.html', './src/**/*.{js,ts,jsx,tsx}'],
  theme: {
    extend: {
      colors: {
        canvas: 'var(--bg-canvas)',
        surface: {
          DEFAULT: 'var(--bg-surface)',
          elevated: 'var(--bg-surface-elevated)',
          muted: 'var(--bg-surface-muted)',
          subtle: 'var(--bg-surface-subtle)',
          chip: 'var(--bg-chip-neutral)',
        },
        border: {
          subtle: 'var(--border-subtle)',
          strong: 'var(--border-strong)',
          focus: 'var(--border-focus)',
        },
        ink: {
          primary: 'var(--text-primary)',
          secondary: 'var(--text-secondary)',
          muted: 'var(--text-muted)',
          onBrand: 'var(--text-on-brand)',
        },
        brand: {
          primary: 'var(--brand-primary)',
          hover: 'var(--brand-primary-hover)',
          tint: 'var(--brand-primary-tint)',
          tintHover: 'var(--brand-primary-tint-hover)',
          border: 'var(--brand-primary-border)',
          accent: 'var(--brand-accent)',
          accentText: 'var(--brand-accent-text)',
          accentTint: 'var(--brand-accent-tint)',
        },
        status: {
          urgentBg: 'var(--status-urgent-bg)',
          urgentBadge: 'var(--status-urgent-badge-bg)',
          urgentBorder: 'var(--status-urgent-border)',
          urgentText: 'var(--status-urgent-text)',
          soonBg: 'var(--status-soon-bg)',
          soonText: 'var(--status-soon-text)',
          soonAccent: 'var(--status-soon-accent)',
          freshBg: 'var(--status-fresh-bg)',
          freshBorder: 'var(--status-fresh-border)',
          freshText: 'var(--status-fresh-text)',
        },
        macro: {
          calories: 'var(--macro-calories)',
          caloriesTrack: 'var(--macro-calories-track)',
          protein: 'var(--macro-protein)',
          proteinTrack: 'var(--macro-protein-track)',
          carbs: 'var(--macro-carbs)',
          carbsTrack: 'var(--macro-carbs-track)',
          fats: 'var(--macro-fats)',
          fatsTrack: 'var(--macro-fats-track)',
        },
      },
      fontFamily: {
        sans: ['var(--font-sans)'],
        mono: ['var(--font-mono)'],
      },
      borderRadius: {
        xs: 'var(--radius-xs)',
        sm: 'var(--radius-sm)',
        md: 'var(--radius-md)',
        lg: 'var(--radius-lg)',
        xl: 'var(--radius-xl)',
        pill: 'var(--radius-pill)',
      },
      boxShadow: {
        card: 'var(--shadow-card)',
        drawer: 'var(--shadow-drawer)',
      },
      spacing: {
        sidebar: 'var(--sidebar-width)',
        layout: 'var(--layout-gap)',
        card: 'var(--card-padding)',
      },
      maxWidth: {
        content: 'var(--content-max-width)',
      },
    },
  },
  plugins: [],
};

export default config;
