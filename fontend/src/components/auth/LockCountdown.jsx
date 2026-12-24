import { useEffect, useRef, useState } from "react";
import { Lock } from "lucide-react";

/** Số giây sang phút:giây. */
function mmss(total) {
  const s = Math.max(0, Math.ceil(total));
  return `${String(Math.floor(s / 60)).padStart(2, "0")}:${String(s % 60).padStart(2, "0")}`;
}

/** 010 FR-013 / FR-024: đếm ngược thời gian tạm khóa; gọi onDone khi hết giờ. */
export default function LockCountdown({ seconds, onDone, text = "Tạm khóa đăng nhập. Thử lại sau" }) {
  const [left, setLeft] = useState(seconds);
  const endAt = useRef(Date.now() + seconds * 1000);
  const doneRef = useRef(onDone);
  doneRef.current = onDone;

  useEffect(() => {
    endAt.current = Date.now() + seconds * 1000;
    setLeft(seconds);
    const t = setInterval(() => {
      const remain = (endAt.current - Date.now()) / 1000;
      if (remain <= 0) {
        clearInterval(t);
        setLeft(0);
        doneRef.current?.();
      } else {
        setLeft(remain);
      }
    }, 1000);
    return () => clearInterval(t);
  }, [seconds]);

  return (
    <div role="alert" aria-live="polite" className="flex items-center gap-2 rounded-lg border border-amber-200 bg-amber-50 px-3 py-2 text-sm text-amber-800">
      <Lock className="h-4 w-4 shrink-0" aria-hidden="true" />
      <span>
        {text} <strong className="tabular-nums">{mmss(left)}</strong>
      </span>
    </div>
  );
}
