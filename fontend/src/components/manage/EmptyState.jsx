/** Trạng thái trống: icon, tiêu đề, mô tả, nút hành động. */
export default function EmptyState({ icon: Icon, title, description, action }) {
  return (
    <div className="rounded-2xl border border-dashed border-slate-300 bg-white px-6 py-10 text-center">
      {Icon && <Icon className="mx-auto h-10 w-10 text-slate-300" aria-hidden="true" />}
      <h3 className="mt-3 font-semibold text-slate-800">{title}</h3>
      {description && <p className="mx-auto mt-1 max-w-md text-sm text-slate-500">{description}</p>}
      {action && <div className="mt-4">{action}</div>}
    </div>
  );
}
