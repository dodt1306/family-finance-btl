import { useState } from "react";
import { Eye, EyeOff } from "lucide-react";

/**
 * Ô mật khẩu có nút ẩn/hiện (009 AccountSection, dùng chung từ 010).
 * Nút ẩn/hiện có aria-label và nằm trong thứ tự Tab (FR-041).
 */
export default function PasswordInput({
  value,
  onChange,
  autoComplete,
  invalid,
  id,
  name,
  ariaDescribedBy,
  placeholder,
  disabled,
  inputRef,
  onBlur,
}) {
  const [show, setShow] = useState(false);
  return (
    <div className="relative">
      <input
        ref={inputRef}
        id={id}
        name={name}
        type={show ? "text" : "password"}
        className={`input w-full pr-10 ${invalid ? "!border-rose-400" : ""}`}
        value={value}
        onChange={(e) => onChange(e.target.value)}
        onBlur={onBlur}
        autoComplete={autoComplete}
        placeholder={placeholder}
        disabled={disabled}
        aria-invalid={invalid || undefined}
        aria-describedby={ariaDescribedBy}
      />
      <button
        type="button"
        onClick={() => setShow((s) => !s)}
        aria-label={show ? "Ẩn mật khẩu" : "Hiện mật khẩu"}
        aria-pressed={show}
        className="absolute inset-y-0 right-0 flex items-center rounded-r-lg px-3 text-slate-400 hover:text-slate-600 focus-visible:outline focus-visible:outline-2 focus-visible:outline-indigo-500"
      >
        {show ? <EyeOff className="h-4 w-4" /> : <Eye className="h-4 w-4" />}
      </button>
    </div>
  );
}
