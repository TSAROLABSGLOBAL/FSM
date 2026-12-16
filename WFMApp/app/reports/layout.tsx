/** Ensure Reports is not statically cached with an outdated client bundle. */
export const dynamic = "force-dynamic"
export const revalidate = 0

export default function ReportsLayout({ children }: { children: React.ReactNode }) {
  return <>{children}</>
}
