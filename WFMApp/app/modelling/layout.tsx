import ModellingLayoutClient from "./ModellingLayoutClient"

export default function ModellingLayout({
  children,
}: {
  children: React.ReactNode
}) {
  return <ModellingLayoutClient>{children}</ModellingLayoutClient>
}
