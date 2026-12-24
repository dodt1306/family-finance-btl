import { Check, X } from "lucide-react";
import { evaluate } from "@/utils/passwordStrength";

const BAR = { weak: "bg-rose-500", medium: "bg-amber-500", strong: "bg-emerald-500" };
const FILLED = { weak: 1, medium: 2, strong: 3 };

/**
 * 010 research R5: thước đo 3 vạch + danh sách quy tắc. rulesFromServer (PASSWORD_TOO_WEAK.data.rules)
 * tô đỏ quy tắc server báo chưa đạt.
 */
export default function PasswordStrengthMeter({ password, username, rulesFromServer, id }) {
  const result = evaluate(password, username);
  const serverFails = new Set(rulesFromServer || []);
  const filled = password ? FILLED[result.level] : 0;
  return (
    <div id={id} className="mt-2 space-y-1.5" aria-live="polite">
      <div className="flex items-center gap-2">
        <div className="flex flex-1 gap-1" aria-hidden="true">
          {[0, 1, 2].map((i) => (
            <span key={i} className={`h-1.5 flex-1 rounded-full ${i < filled ? BAR[result.level] : "bg-slate-200"}`} />
          ))}
        </div>
        {password && <span className="text-xs font-medium text-slate-600">Độ mạnh: {result.label}</span>}
      </div>
      <ul className="grid grid-cols-1 gap-x-3 gap-y-0.5 text-xs sm:grid-cols-2">
        {result.rules.map((r) => {
          const ok = r.ok && !serverFails.has(r.id);
          return (
            <li key={r.id} className={`flex items-center gap-1 ${ok ? "text-emerald-700" : password ? "text-rose-600" : "text-slate-500"}`}>
              {ok ? <Check className="h-3.5 w-3.5" aria-hidden="true" /> : <X className="h-3.5 w-3.5" aria-hidden="true" />}
              <span>{r.label}</span>
              <span className="sr-only">{ok ? "(đạt)" : "(chưa đạt)"}</span>
            </li>
          );
        })}
        {(result.tooLong || serverFails.has("MAX_LENGTH")) && (
          <li className="flex items-center gap-1 text-rose-600">
            <X className="h-3.5 w-3.5" aria-hidden="true" /> Tối đa 64 ký tự
          </li>
        )}
      </ul>
    </div>
  );
}
