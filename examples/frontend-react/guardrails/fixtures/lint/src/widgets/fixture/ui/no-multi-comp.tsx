function Helper({ label }: { label: string }) {
  return <span>{label}</span>;
}

export function TwoComponents({ label }: { label: string }) {
  return <Helper label={label} />;
}
