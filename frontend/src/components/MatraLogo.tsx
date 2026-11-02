import { useId } from 'react';

export type MatraMarkVariant = 'basil' | 'white' | 'tile';

interface MatraMarkProps {
  variant?: MatraMarkVariant;
  className?: string;
}

function MeasuringBowlPaths({
  bowlFill,
  tickFill,
  maskId,
}: {
  bowlFill: string;
  tickFill?: string;
  maskId?: string;
}) {
  return (
    <g>
      <path
        d="M14 34C14 31.7909 15.7909 30 18 30H82C84.2091 30 86 31.7909 86 34C86 52.8 74.2 68.4 58 73.2V77C58 79.2091 56.2091 81 54 81H46C43.7909 81 42 79.2091 42 77V73.2C25.8 68.4 14 52.8 14 34Z"
        fill={bowlFill}
        mask={maskId ? `url(#${maskId})` : undefined}
      />
      {tickFill && (
        <g fill={tickFill}>
          <rect x="21" y="30" width="3" height="11" rx="1.5" />
          <rect x="27" y="30" width="2.5" height="7" rx="1.25" />
          <rect x="32.5" y="30" width="2.5" height="7" rx="1.25" />
          <rect x="38" y="30" width="3" height="11" rx="1.5" />
          <rect x="44" y="30" width="2.5" height="7" rx="1.25" />
          <rect x="49.5" y="30" width="2.5" height="7" rx="1.25" />
          <rect x="55" y="30" width="3" height="11" rx="1.5" />
          <rect x="61" y="30" width="2.5" height="7" rx="1.25" />
          <rect x="66.5" y="30" width="2.5" height="7" rx="1.25" />
          <rect x="78" y="30" width="3" height="11" rx="1.5" />
        </g>
      )}
      {/* Terracotta exact-measure marker tick */}
      <rect x="72" y="24" width="3.5" height="17" rx="1.75" fill="#D96B27" />
    </g>
  );
}

/**
 * Crisp inline vector Matra measuring-bowl + terracotta-tick mark.
 */
export function MatraMark({ variant = 'tile', className = 'h-9 w-9' }: MatraMarkProps) {
  const rawId = useId();
  const maskId = `matra-bowl-mask-${rawId.replace(/:/g, '')}`;

  if (variant === 'tile') {
    return (
      <svg
        viewBox="0 0 100 100"
        fill="none"
        xmlns="http://www.w3.org/2000/svg"
        className={className}
        aria-hidden="true"
      >
        <rect width="100" height="100" rx="22" fill="#1B5E3A" />
        <MeasuringBowlPaths bowlFill="#FFFFFF" tickFill="#1B5E3A" />
      </svg>
    );
  }

  if (variant === 'white') {
    return (
      <svg
        viewBox="10 20 80 65"
        fill="none"
        xmlns="http://www.w3.org/2000/svg"
        className={className}
        aria-hidden="true"
      >
        <MeasuringBowlPaths bowlFill="#FFFFFF" tickFill="#1B5E3A" />
      </svg>
    );
  }

  return (
    <svg
      viewBox="10 20 80 65"
      fill="none"
      xmlns="http://www.w3.org/2000/svg"
      className={className}
      aria-hidden="true"
    >
      <defs>
        <mask id={maskId}>
          <rect x="10" y="20" width="80" height="65" fill="white" />
          <g fill="black">
            <rect x="21" y="30" width="3" height="11" rx="1.5" />
            <rect x="27" y="30" width="2.5" height="7" rx="1.25" />
            <rect x="32.5" y="30" width="2.5" height="7" rx="1.25" />
            <rect x="38" y="30" width="3" height="11" rx="1.5" />
            <rect x="44" y="30" width="2.5" height="7" rx="1.25" />
            <rect x="49.5" y="30" width="2.5" height="7" rx="1.25" />
            <rect x="55" y="30" width="3" height="11" rx="1.5" />
            <rect x="61" y="30" width="2.5" height="7" rx="1.25" />
            <rect x="66.5" y="30" width="2.5" height="7" rx="1.25" />
            <rect x="71.5" y="24" width="4.5" height="17.5" rx="2" />
            <rect x="78" y="30" width="3" height="11" rx="1.5" />
          </g>
        </mask>
      </defs>
      <MeasuringBowlPaths bowlFill="#1B5E3A" maskId={maskId} />
    </svg>
  );
}

interface MatraLockupProps {
  theme?: 'light' | 'dark';
  subtitle?: string;
  markVariant?: MatraMarkVariant;
  markClassName?: string;
  className?: string;
}

/**
 * Horizontal Matra brand lockup combining the measuring-bowl mark and wordmark.
 */
export function MatraLockup({
  theme = 'light',
  subtitle,
  markVariant = 'tile',
  markClassName = 'h-9 w-9 shrink-0',
  className = '',
}: MatraLockupProps) {
  const isDark = theme === 'dark';

  return (
    <div className={`inline-flex items-center gap-2.5 ${className}`}>
      <MatraMark variant={markVariant} className={markClassName} />
      <div className="leading-none">
        <div
          className={`text-lg font-semibold tracking-tight ${
            isDark ? 'text-white' : 'text-[#172820]'
          }`}
        >
          Matra
        </div>
        {subtitle && (
          <div
            className={`mt-0.5 text-xs ${
              isDark ? 'text-white/75' : 'text-ink-muted'
            }`}
          >
            {subtitle}
          </div>
        )}
      </div>
    </div>
  );
}
