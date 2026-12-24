import {
  DndContext, KeyboardSensor, PointerSensor, TouchSensor, closestCenter, useSensor, useSensors,
} from "@dnd-kit/core";
import { SortableContext, arrayMove, rectSortingStrategy, sortableKeyboardCoordinates, useSortable } from "@dnd-kit/sortable";
import { WIDTH_CLASS } from "./WidgetFrame";

/**
 * 008 FR-016 / FR-017 (research R2): lưới 12 cột; mỗi ô col-span theo w; dưới md mọi ô một cột theo đúng thứ tự.
 * Chế độ chỉnh: kéo thả bằng chuột / chạm / bàn phím (dnd-kit); ngoài ra có nút Lên / Xuống trong menu ô.
 */
export default function WidgetGrid({ widgets, editing, onReorder, renderWidget }) {
  const sensors = useSensors(
    useSensor(PointerSensor, { activationConstraint: { distance: 6 } }),
    useSensor(TouchSensor, { activationConstraint: { delay: 180, tolerance: 6 } }),
    useSensor(KeyboardSensor, { coordinateGetter: sortableKeyboardCoordinates }),
  );

  const onDragEnd = ({ active, over }) => {
    if (!over || active.id === over.id) return;
    const from = widgets.findIndex((w) => w.id === active.id);
    const to = widgets.findIndex((w) => w.id === over.id);
    if (from >= 0 && to >= 0) onReorder(arrayMove(widgets, from, to));
  };

  if (!editing) {
    return (
      <div className="grid grid-cols-12 gap-3 sm:gap-4">
        {widgets.map((w, i) => (
          <div key={w.id} className={WIDTH_CLASS[w.w] || WIDTH_CLASS[6]}>{renderWidget(w, i, {})}</div>
        ))}
      </div>
    );
  }

  const grid = (
    <div className="grid grid-cols-12 gap-3 sm:gap-4">
      {widgets.map((w, i) => (
        <SortableCell key={w.id} widget={w} disabled={false}>
          {(dragHandleProps) => renderWidget(w, i, dragHandleProps)}
        </SortableCell>
      ))}
    </div>
  );

  return (
    <DndContext sensors={sensors} collisionDetection={closestCenter} onDragEnd={onDragEnd}
      accessibility={{
        screenReaderInstructions: { draggable: "Nhấn Space để nhấc ô, dùng phím mũi tên để di chuyển, Space để thả, Esc để hủy." },
      }}>
      <SortableContext items={widgets.map((w) => w.id)} strategy={rectSortingStrategy}>
        {grid}
      </SortableContext>
    </DndContext>
  );
}

/** Ô biểu đồ kéo thả được. */
function SortableCell({ widget, disabled, children }) {
  const { attributes, listeners, setNodeRef, transform, transition, isDragging } = useSortable({ id: widget.id, disabled });
  const style = {
    transform: transform ? `translate3d(${transform.x}px, ${transform.y}px, 0)` : undefined,
    transition,
    zIndex: isDragging ? 30 : undefined,
    opacity: isDragging ? 0.85 : 1,
  };
  return (
    <div ref={setNodeRef} style={style} className={WIDTH_CLASS[widget.w] || WIDTH_CLASS[6]}>
      {children(disabled ? {} : { ...attributes, ...listeners })}
    </div>
  );
}
