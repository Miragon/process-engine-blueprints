import { useQueryClient } from "@tanstack/react-query";
import { toast } from "@/shared/ui";
import { useCopy } from "@/shared/i18n";
import { useSelectAlternative } from "@/shared/api/generated/endpoints";
import { leasingApplicationKeys } from "@/entities/leasing-application";
import { pendingClarificationKeys } from "@/entities/user-task";

/**
 * Owns the WRITE for the back-office inbox: resolve a clarify-alternative task through the domain
 * (never a raw task id). Invalidates the list, this case, and the inbox.
 */
export function useSelectAlternativeAction(applicationId: string, onResolved?: () => void) {
  const copy = useCopy();
  const queryClient = useQueryClient();
  return useSelectAlternative({
    mutation: {
      onSuccess: async () => {
        await Promise.all([
          queryClient.invalidateQueries({ queryKey: leasingApplicationKeys.all }),
          queryClient.invalidateQueries({ queryKey: leasingApplicationKeys.detail(applicationId) }),
          queryClient.invalidateQueries({ queryKey: pendingClarificationKeys.all }),
        ]);
        toast.success(copy.clarify.successToast);
        onResolved?.();
      },
      onError: () => toast.error(copy.clarify.errorToast),
    },
  });
}
