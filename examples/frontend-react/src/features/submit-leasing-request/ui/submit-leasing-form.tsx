import { useMemo } from "react";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { Button, Field, Input } from "@/shared/ui";
import { useCopy } from "@/shared/i18n";
import { useListBikes, type BikeDto } from "@/entities/bike";
import { makeSubmitFormSchema, type SubmitFormValues } from "../model/submit-form-schema";
import { useSubmitLeasingRequestAction } from "../api/use-submit-leasing-request";
import { BikeSelectField } from "./bike-select-field";

/** The leasing request form. The new application's id goes back to the page, which owns navigation. */
export function SubmitLeasingForm({ onCreated }: { onCreated: (applicationId: string) => void }) {
  const copy = useCopy();
  const bikes = useListBikes();

  const schema = useMemo(() => makeSubmitFormSchema(copy), [copy]);

  const {
    register,
    handleSubmit,
    control,
    setValue,
    formState: { errors },
  } = useForm<SubmitFormValues>({
    resolver: zodResolver(schema),
    defaultValues: { customerName: "", email: "", bikeId: "", bikeModel: "" },
  });

  const submit = useSubmitLeasingRequestAction(onCreated);

  const onSubmit = handleSubmit((values) => submit.mutate({ data: values }));

  const bikeList: BikeDto[] = bikes.data ?? [];

  return (
    <form onSubmit={onSubmit} className="flex max-w-xl flex-col gap-5" noValidate>
      <Field label={copy.submit.customerName} required error={errors.customerName?.message}>
        <Input {...register("customerName")} autoComplete="name" />
      </Field>

      <Field label={copy.submit.email} required error={errors.email?.message}>
        <Input type="email" {...register("email")} autoComplete="email" />
      </Field>

      <div className="grid grid-cols-2 gap-4">
        <Field label={copy.submit.age} required error={errors.age?.message}>
          <Input type="number" inputMode="numeric" {...register("age", { valueAsNumber: true })} />
        </Field>
        <Field
          label={copy.submit.monthlyNetIncome}
          required
          error={errors.monthlyNetIncome?.message}
        >
          <Input
            type="number"
            inputMode="numeric"
            {...register("monthlyNetIncome", { valueAsNumber: true })}
          />
        </Field>
      </div>

      <BikeSelectField
        control={control}
        bikes={bikeList}
        error={errors.bikeId?.message}
        onBikeChosen={(bike) => setValue("bikeModel", bike?.model ?? "", { shouldValidate: true })}
      />

      <div>
        <Button type="submit" disabled={submit.isPending}>
          {submit.isPending ? copy.submit.submitting : copy.submit.submit}
        </Button>
      </div>
    </form>
  );
}
