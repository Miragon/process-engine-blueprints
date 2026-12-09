import { Table, TBody, TD, TH, THead, TR } from "@/shared/ui";
import { useCopy } from "@/shared/i18n";
import { formatDateTime } from "@/shared/lib";
import {
  StatusBadge,
  type LeasingApplicationSummaryDto,
  type LeasingStatus,
} from "@/entities/leasing-application";
import { StatusFilter } from "./status-filter";

/** The application list table plus its status filter bar. Filter state lives in the URL, not here. */
export function ApplicationTable({
  items,
  status,
  onStatusChange,
  onSelect,
}: {
  items: LeasingApplicationSummaryDto[];
  status: LeasingStatus | null;
  onStatusChange: (status: LeasingStatus | null) => void;
  onSelect: (applicationId: string) => void;
}) {
  const copy = useCopy();
  return (
    <div className="flex flex-col gap-4">
      <StatusFilter status={status} onStatusChange={onStatusChange} />

      <Table>
        <THead>
          <TR>
            <TH>{copy.list.columnCustomer}</TH>
            <TH>{copy.list.columnBike}</TH>
            <TH>{copy.list.columnStatus}</TH>
            <TH>{copy.list.columnCreated}</TH>
          </TR>
        </THead>
        <TBody>
          {items.map((item) => (
            <TR
              key={item.applicationId}
              className="cursor-pointer hover:bg-grau"
              onClick={() => onSelect(item.applicationId)}
            >
              <TD>{item.customerName}</TD>
              <TD>{item.bikeModel ?? item.bikeId}</TD>
              <TD>
                <StatusBadge status={item.status} />
              </TD>
              <TD>{formatDateTime(item.createdAt)}</TD>
            </TR>
          ))}
        </TBody>
      </Table>
    </div>
  );
}
