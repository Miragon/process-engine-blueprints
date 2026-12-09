import { Controller, type Control } from "react-hook-form";
import { Field, Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/shared/ui";
import { useCopy } from "@/shared/i18n";
import { bikeOptionLabel, type BikeDto } from "@/entities/bike";
import type { SubmitFormValues } from "../model/submit-form-schema";

/** The bike picker of the submit form. Choosing a bike also hands its model back to the form. */
export function BikeSelectField({
  control,
  bikes,
  error,
  onBikeChosen,
}: {
  control: Control<SubmitFormValues>;
  bikes: BikeDto[];
  error?: string;
  onBikeChosen: (bike: BikeDto | undefined) => void;
}) {
  const copy = useCopy();
  return (
    <Controller
      control={control}
      name="bikeId"
      render={({ field }) => (
        <Field label={copy.submit.bike} required error={error}>
          <Select
            value={field.value || undefined}
            onValueChange={(bikeId) => {
              field.onChange(bikeId);
              onBikeChosen(bikes.find((b) => b.bikeId === bikeId));
            }}
          >
            <SelectTrigger aria-invalid={error ? true : undefined}>
              <SelectValue placeholder={copy.submit.bikePlaceholder} />
            </SelectTrigger>
            <SelectContent>
              {bikes.map((bike) => (
                <SelectItem key={bike.bikeId} value={bike.bikeId}>
                  {bikeOptionLabel(bike, copy)}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </Field>
      )}
    />
  );
}
