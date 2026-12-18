import * as React from "react";
import { Select as RadixSelect } from "radix-ui";
import { Check, ChevronDown, ChevronUp } from "lucide-react";
import { cn } from "@/shared/lib/cn";

/** The attributes a `Field` wires onto its control. */
interface SelectFieldAttributes {
  id?: string;
  "aria-invalid"?: boolean;
  "aria-describedby"?: string;
}

const SelectFieldContext = React.createContext<SelectFieldAttributes>({});

/**
 * Radix's root renders no element, so the attributes a `Field` gives its control are handed on to the trigger:
 * the label then names the trigger and the error describes it.
 */
export function Select({
  id,
  "aria-invalid": ariaInvalid,
  "aria-describedby": ariaDescribedBy,
  ...props
}: React.ComponentProps<typeof RadixSelect.Root> & SelectFieldAttributes) {
  return (
    <SelectFieldContext.Provider
      value={{ id, "aria-invalid": ariaInvalid, "aria-describedby": ariaDescribedBy }}
    >
      <RadixSelect.Root {...props} />
    </SelectFieldContext.Provider>
  );
}
export const SelectGroup = RadixSelect.Group;
export const SelectValue = RadixSelect.Value;

export const SelectTrigger = React.forwardRef<
  React.ComponentRef<typeof RadixSelect.Trigger>,
  React.ComponentPropsWithoutRef<typeof RadixSelect.Trigger>
>(({ className, children, ...props }, ref) => (
  <RadixSelect.Trigger
    {...React.useContext(SelectFieldContext)}
    ref={ref}
    className={cn(
      "flex h-10 w-full items-center justify-between rounded-md border border-schwarz/15 bg-weiss px-3 py-2 text-body text-schwarz shadow-sm transition-colors duration-[var(--duration-fast)] ease-standard",
      "data-[placeholder]:text-schwarz/40",
      "focus-visible:border-blau focus-visible:ring-2 focus-visible:ring-blau/30 focus-visible:outline-none",
      "aria-[invalid=true]:border-danger aria-[invalid=true]:ring-danger/30",
      "disabled:cursor-not-allowed disabled:opacity-50",
      "[&>span]:line-clamp-1",
      className,
    )}
    {...props}
  >
    {children}
    <RadixSelect.Icon asChild>
      <ChevronDown className="size-4 opacity-60" strokeWidth={1.75} />
    </RadixSelect.Icon>
  </RadixSelect.Trigger>
));
SelectTrigger.displayName = "SelectTrigger";

export const SelectContent = React.forwardRef<
  React.ComponentRef<typeof RadixSelect.Content>,
  React.ComponentPropsWithoutRef<typeof RadixSelect.Content>
>(({ className, children, position = "popper", ...props }, ref) => (
  <RadixSelect.Portal>
    <RadixSelect.Content
      ref={ref}
      position={position}
      className={cn(
        "relative z-50 max-h-96 min-w-[8rem] overflow-hidden rounded-md border border-schwarz/10 bg-weiss text-schwarz shadow-lg",
        position === "popper" && "data-[side=bottom]:translate-y-1 data-[side=top]:-translate-y-1",
        className,
      )}
      {...props}
    >
      <RadixSelect.ScrollUpButton className="flex h-6 items-center justify-center">
        <ChevronUp className="size-4" strokeWidth={1.75} />
      </RadixSelect.ScrollUpButton>
      <RadixSelect.Viewport
        className={cn(
          "p-1",
          position === "popper" &&
            "h-[var(--radix-select-trigger-height)] w-full min-w-[var(--radix-select-trigger-width)]",
        )}
      >
        {children}
      </RadixSelect.Viewport>
      <RadixSelect.ScrollDownButton className="flex h-6 items-center justify-center">
        <ChevronDown className="size-4" strokeWidth={1.75} />
      </RadixSelect.ScrollDownButton>
    </RadixSelect.Content>
  </RadixSelect.Portal>
));
SelectContent.displayName = "SelectContent";

export const SelectLabel = React.forwardRef<
  React.ComponentRef<typeof RadixSelect.Label>,
  React.ComponentPropsWithoutRef<typeof RadixSelect.Label>
>(({ className, ...props }, ref) => (
  <RadixSelect.Label
    ref={ref}
    className={cn("px-2 py-1.5 text-klein font-medium text-schwarz/60", className)}
    {...props}
  />
));
SelectLabel.displayName = "SelectLabel";

export const SelectItem = React.forwardRef<
  React.ComponentRef<typeof RadixSelect.Item>,
  React.ComponentPropsWithoutRef<typeof RadixSelect.Item>
>(({ className, children, ...props }, ref) => (
  <RadixSelect.Item
    ref={ref}
    className={cn(
      "relative flex w-full cursor-default items-center rounded-sm py-1.5 pr-8 pl-2 text-body text-schwarz outline-none select-none",
      "focus:bg-grau data-[state=checked]:font-medium",
      "data-[disabled]:pointer-events-none data-[disabled]:opacity-50",
      className,
    )}
    {...props}
  >
    <span className="absolute right-2 flex size-4 items-center justify-center">
      <RadixSelect.ItemIndicator>
        <Check className="size-4 text-blau" strokeWidth={1.75} />
      </RadixSelect.ItemIndicator>
    </span>
    <RadixSelect.ItemText>{children}</RadixSelect.ItemText>
  </RadixSelect.Item>
));
SelectItem.displayName = "SelectItem";
