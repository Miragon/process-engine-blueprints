import { useState } from "react";
import {
  Button,
  Field,
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/shared/ui";
import { useCopy } from "@/shared/i18n";
import { useListBikes } from "@/entities/bike";
import { useSelectAlternativeAction } from "../api/use-select-alternative";

/**
 * Resolves a clarify-alternative task: confirming picks an available bike; rejecting closes the case
 * with no alternative.
 */
export function ClarifyAlternativeForm({
  applicationId,
  onResolved,
}: {
  applicationId: string;
  onResolved?: () => void;
}) {
  const copy = useCopy();
  const bikes = useListBikes();
  const [bikeId, setBikeId] = useState<string>("");
  const mutation = useSelectAlternativeAction(applicationId, onResolved);

  const availableBikes = (bikes.data ?? []).filter((bike) => bike.available);

  const confirm = () => {
    const bike = availableBikes.find((b) => b.bikeId === bikeId);
    if (!bike) return;
    mutation.mutate({
      applicationId,
      data: { alternativeFound: true, bikeId: bike.bikeId, bikeModel: bike.model },
    });
  };

  const reject = () => {
    mutation.mutate({ applicationId, data: { alternativeFound: false } });
  };

  return (
    <div className="flex flex-col gap-4">
      <Field label={copy.clarify.alternativeBike}>
        <Select value={bikeId || undefined} onValueChange={setBikeId}>
          <SelectTrigger>
            <SelectValue placeholder={copy.clarify.bikePlaceholder} />
          </SelectTrigger>
          <SelectContent>
            {availableBikes.map((bike) => (
              <SelectItem key={bike.bikeId} value={bike.bikeId}>
                {bike.model}
              </SelectItem>
            ))}
          </SelectContent>
        </Select>
      </Field>
      <div className="flex gap-3">
        <Button onClick={confirm} disabled={!bikeId || mutation.isPending}>
          {copy.clarify.confirm}
        </Button>
        <Button variant="secondary" onClick={reject} disabled={mutation.isPending}>
          {copy.clarify.reject}
        </Button>
      </div>
    </div>
  );
}
