import { useState } from "react";
import { UserPlus } from "lucide-react";
import { ErrorState, SkeletonList } from "@/components/manage";
import useFamily from "@/hooks/useFamily";
import FamilyHeader from "./FamilyHeader";
import MemberList from "./MemberList";
import PendingInvitations from "./PendingInvitations";
import InviteMemberModal from "./InviteMemberModal";
import FamilyActivityFeed from "./FamilyActivityFeed";
import LeaveFamilyButton from "./LeaveFamilyButton";

const MAX_PENDING = 20;

/** 010 contracts/ui-flows.md §5 (US3, US4): Cài đặt → Gia đình. */
export default function FamilySection() {
  const f = useFamily();
  const [inviting, setInviting] = useState(false);

  if (f.loading) return <SkeletonList rows={4} />;
  if (f.error) return <ErrorState message={f.error} onRetry={f.reload} />;

  const full = f.invitations.length >= MAX_PENDING;
  const inviteButton = f.isAdmin ? (
    <button type="button" onClick={() => setInviting(true)} disabled={full}
      title={full ? "Đã có 20 lời mời đang chờ: hãy thu hồi bớt" : undefined}
      className="btn btn-sm btn-primary inline-flex items-center gap-1.5 disabled:opacity-50">
      <UserPlus className="h-4 w-4" aria-hidden="true" /> Mời thành viên
    </button>
  ) : null;

  return (
    <div className="space-y-4">
      <FamilyHeader family={f.family} isAdmin={f.isAdmin} onRename={f.rename} />
      <MemberList
        members={f.members}
        isAdmin={f.isAdmin}
        familyName={f.family?.name}
        onChangeRole={f.changeRole}
        onRemove={f.removeMember}
        headerAction={inviteButton}
      />
      {f.isAdmin && <PendingInvitations invitations={f.invitations} onRevoke={f.revokeInvitation} />}
      <FamilyActivityFeed activities={f.activities} hasMore={f.hasMoreActivities} loadingMore={f.loadingMore} onLoadMore={f.loadMore} />
      <LeaveFamilyButton family={f.family} onLeave={f.leave} />
      <InviteMemberModal open={inviting} onClose={() => setInviting(false)} onCreate={f.createInvitation} />
    </div>
  );
}
