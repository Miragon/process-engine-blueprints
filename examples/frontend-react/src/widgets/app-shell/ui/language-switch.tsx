import { cn } from "@/shared/lib";
import { LOCALES, useCopy, useLocale } from "@/shared/i18n";

/** Compact DE/EN toggle. Labels are the locale codes, so the switch reads the same in every locale. */
export function LanguageSwitch() {
  const copy = useCopy();
  const { locale, setLocale } = useLocale();
  return (
    <div
      role="group"
      aria-label={copy.nav.language}
      className="ml-2 flex items-center gap-0.5 rounded-md border border-schwarz/10 p-0.5"
    >
      {LOCALES.map((code) => (
        <button
          key={code}
          type="button"
          onClick={() => setLocale(code)}
          aria-pressed={locale === code}
          className={cn(
            "rounded px-2 py-1 text-klein font-medium uppercase transition-colors",
            locale === code
              ? "bg-blau text-weiss"
              : "text-schwarz/60 hover:bg-grau hover:text-schwarz",
          )}
        >
          {code}
        </button>
      ))}
    </div>
  );
}
