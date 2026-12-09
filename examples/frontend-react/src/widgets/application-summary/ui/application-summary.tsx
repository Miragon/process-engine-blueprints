import { Card, CardContent, CardHeader, CardTitle } from "@/shared/ui";
import { useCopy } from "@/shared/i18n";
import { formatDateTime, formatEuro } from "@/shared/lib";
import { StatusBadge, type LeasingApplicationDto } from "@/entities/leasing-application";
import { SummaryRow } from "./summary-row";

/** Header card for the detail page: who, which bike, status, money and the audit fields. */
export function ApplicationSummary({ application }: { application: LeasingApplicationDto }) {
  const copy = useCopy();
  return (
    <Card>
      <CardHeader className="flex flex-row items-center justify-between">
        <CardTitle>{application.customerName}</CardTitle>
        <StatusBadge status={application.status} />
      </CardHeader>
      <CardContent>
        <dl>
          <SummaryRow label={copy.detail.email} value={application.email} />
          <SummaryRow label={copy.detail.age} value={`${application.age} ${copy.detail.years}`} />
          <SummaryRow label={copy.detail.income} value={formatEuro(application.monthlyNetIncome)} />
          <SummaryRow
            label={copy.detail.bike}
            value={application.bikeModel ?? application.bikeId}
          />
          <SummaryRow label={copy.detail.created} value={formatDateTime(application.createdAt)} />
          {application.orderId ? (
            <SummaryRow label={copy.detail.order} value={application.orderId} />
          ) : null}
          {application.contractId ? (
            <SummaryRow label={copy.detail.contract} value={application.contractId} />
          ) : null}
        </dl>
      </CardContent>
    </Card>
  );
}
