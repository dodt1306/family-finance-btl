import { useState } from "react";
import { PageHeader } from "@/components/manage";
import { useNavigation } from "@/contexts/NavigationContext";
import SettingsNav, { SETTINGS_SECTIONS } from "@/components/settings/SettingsNav";
import GmailSection from "@/components/settings/gmail/GmailSection";
import AutomationSection from "@/components/settings/AutomationSection";
import AccountSection from "@/components/settings/AccountSection";
import FamilySection from "@/components/settings/family/FamilySection";

/**
 * 009: trang Cài đặt (thay mục "Gmail" trên menu). Mục: Kết nối Gmail, Tự động hóa đơn hàng, Gia đình (010),
 * Tài khoản của tôi.
 * Đổi mục đi qua navigate("settings", { section }) để dùng chung cơ chế hỏi khi còn thay đổi chưa lưu (R20).
 * gmailResult / linkId: kết quả liên kết khi Google trả người dùng về (R13).
 */
export default function SettingsPage({ section, gmailResult, linkId, onAttentionChanged }) {
  const { navigate } = useNavigation();
  const active = SETTINGS_SECTIONS.some((s) => s.id === section) ? section : "gmail";
  const [gmailBadge, setGmailBadge] = useState(0);

  const changed = () => onAttentionChanged?.();

  return (
    <div className="mx-auto max-w-6xl space-y-4 px-4 py-5 sm:px-6">
      <PageHeader title="Cài đặt" description="Kết nối Gmail, quy tắc tự động cho đơn hàng, gia đình và tài khoản của bạn." />

      <div className="flex flex-col gap-4 lg:flex-row lg:items-start">
        <aside className="lg:sticky lg:top-4 lg:w-60 lg:shrink-0">
          <SettingsNav active={active} onSelect={(id) => navigate("settings", { section: id })}
            badges={{ gmail: gmailBadge }} />
        </aside>

        <section className="min-w-0 flex-1">
          {active === "gmail" && (
            <GmailSection
              gmailResult={gmailResult}
              linkId={linkId}
              onChanged={changed}
              onAttentionCount={setGmailBadge}
            />
          )}
          {active === "automation" && <AutomationSection />}
          {active === "family" && <FamilySection />}
          {active === "account" && <AccountSection />}
        </section>
      </div>
    </div>
  );
}
