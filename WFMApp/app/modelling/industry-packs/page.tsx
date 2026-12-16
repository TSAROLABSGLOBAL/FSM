"use client"

import React, { useEffect, useRef, useState } from "react"
import Link from "next/link"
import { AppShell } from "@/components/app-shell"
import {
  ArrowDownTrayIcon,
  CheckCircleIcon,
  ClockIcon,
  CubeIcon,
  XMarkIcon,
} from "@heroicons/react/24/outline"
import {
  IndustryPackDetail,
  IndustryPackSummary,
  industryPackApiService,
} from "@/services/processApi"
import { useAuth } from "@/contexts/auth-context"
import { useToast } from "@/hooks/use-toast"

const INDUSTRY_LABELS: Record<string, string> = {
  telco: "Telco / Fiber",
  grid: "Electric grid",
  roofing: "Roofing",
  plumbing: "Plumbing",
}

export default function IndustryPacksPage() {
  const { toast } = useToast()
  const { user } = useAuth()
  const [packs, setPacks] = useState<IndustryPackSummary[]>([])
  const [loading, setLoading] = useState(false)
  const [selectedId, setSelectedId] = useState<string | null>(null)
  const [detail, setDetail] = useState<IndustryPackDetail | null>(null)
  const [detailLoading, setDetailLoading] = useState(false)
  const [installing, setInstalling] = useState(false)
  const [deployOnInstall, setDeployOnInstall] = useState(false)
  const [keyPrefix, setKeyPrefix] = useState("")
  const loaded = useRef(false)

  useEffect(() => {
    if (loaded.current) return
    loaded.current = true
    void loadPacks()
  }, [])

  useEffect(() => {
    if (!selectedId) {
      setDetail(null)
      return
    }
    void loadDetail(selectedId)
  }, [selectedId])

  async function loadPacks() {
    setLoading(true)
    try {
      setPacks(await industryPackApiService.list())
    } catch (e: unknown) {
      toast({ title: "Failed to load industry packs", description: String(e), variant: "destructive" })
    } finally {
      setLoading(false)
    }
  }

  async function loadDetail(packId: string) {
    setDetailLoading(true)
    try {
      setDetail(await industryPackApiService.get(packId))
    } catch (e: unknown) {
      toast({ title: "Failed to load pack details", description: String(e), variant: "destructive" })
      setSelectedId(null)
    } finally {
      setDetailLoading(false)
    }
  }

  async function handleInstall(pack: IndustryPackSummary) {
    if (!pack.available) return
    setInstalling(true)
    try {
      const resp = await industryPackApiService.install(pack.id, {
        deploy: deployOnInstall,
        process_key_prefix: keyPrefix.trim() || undefined,
        installed_by: user?.username || user?.email || "designer",
      })
      toast({
        title: "Industry pack installed",
        description: resp.message,
      })
      setSelectedId(null)
      setDeployOnInstall(false)
      setKeyPrefix("")
    } catch (e: unknown) {
      toast({ title: "Install failed", description: String(e), variant: "destructive" })
    } finally {
      setInstalling(false)
    }
  }

  return (
    <AppShell
      title="Industry packs"
      subtitle="Pre-packaged workflows — clone, edit, deploy"
    >
      <div className="p-6 max-w-6xl mx-auto space-y-6">
        <div className="flex flex-col gap-4 sm:flex-row sm:items-start sm:justify-between">
          <div>
            <h1 className="text-2xl font-bold text-gray-900">Industry solution packs</h1>
            <p className="text-sm text-gray-500 mt-1 max-w-2xl">
              Oracle-style starter workflows by vertical. Install a pack into your tenant, then
              customize activities and roles in the designer with minimal changes.
            </p>
          </div>
          <Link
            href="/modelling/definitions"
            className="inline-flex items-center gap-2 px-4 py-2 border border-gray-300 text-sm font-medium rounded-lg text-gray-700 hover:bg-gray-50 shrink-0"
          >
            View my definitions
          </Link>
        </div>

        {loading && (
          <div className="text-center py-12 text-gray-400">Loading industry packs…</div>
        )}

        {!loading && (
          <div className="grid gap-4 sm:grid-cols-2">
            {packs.map((pack) => (
              <button
                key={pack.id}
                type="button"
                onClick={() => setSelectedId(pack.id)}
                className="text-left bg-white border border-gray-200 rounded-xl p-5 shadow-sm hover:shadow-md hover:border-blue-200 transition-all"
              >
                <div className="flex items-start justify-between gap-3">
                  <div className="flex items-center gap-3 min-w-0">
                    <div className="flex size-10 shrink-0 items-center justify-center rounded-lg bg-blue-50 text-blue-600">
                      <CubeIcon className="w-5 h-5" />
                    </div>
                    <div className="min-w-0">
                      <h2 className="text-base font-semibold text-gray-900 truncate">{pack.name}</h2>
                      <p className="text-xs text-gray-400 mt-0.5">
                        {INDUSTRY_LABELS[pack.industry] ?? pack.industry} · v{pack.version}
                      </p>
                    </div>
                  </div>
                  {pack.available ? (
                    <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-full text-xs font-medium bg-green-100 text-green-800 shrink-0">
                      <CheckCircleIcon className="w-3 h-3" /> Available
                    </span>
                  ) : (
                    <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-full text-xs font-medium bg-gray-100 text-gray-600 shrink-0">
                      <ClockIcon className="w-3 h-3" /> Coming soon
                    </span>
                  )}
                </div>
                <p className="text-sm text-gray-500 mt-3 line-clamp-2">{pack.description}</p>
                <p className="text-xs text-gray-400 mt-3">
                  {pack.process_count} process{pack.process_count === 1 ? "" : "es"} ·{" "}
                  {pack.roles?.length ?? 0} role{pack.roles?.length === 1 ? "" : "s"}
                </p>
              </button>
            ))}
          </div>
        )}

        {selectedId && (
          <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/40">
            <div
              className="bg-white rounded-xl shadow-xl max-w-lg w-full max-h-[90vh] overflow-y-auto"
              role="dialog"
              aria-labelledby="pack-detail-title"
            >
              <div className="flex items-start justify-between gap-4 p-5 border-b border-gray-100">
                <div>
                  <h2 id="pack-detail-title" className="text-lg font-semibold text-gray-900">
                    {detail?.name ?? selectedId}
                  </h2>
                  {detail && (
                    <p className="text-sm text-gray-500 mt-0.5">
                      {INDUSTRY_LABELS[detail.industry] ?? detail.industry} · v{detail.version}
                    </p>
                  )}
                </div>
                <button
                  type="button"
                  onClick={() => setSelectedId(null)}
                  className="p-1 rounded-lg text-gray-400 hover:bg-gray-100 hover:text-gray-600"
                  aria-label="Close"
                >
                  <XMarkIcon className="w-5 h-5" />
                </button>
              </div>

              <div className="p-5 space-y-5">
                {detailLoading && (
                  <p className="text-sm text-gray-400 text-center py-8">Loading pack…</p>
                )}

                {detail && !detailLoading && (
                  <>
                    <p className="text-sm text-gray-600">{detail.description}</p>

                    {detail.processes.length > 0 && (
                      <div>
                        <h3 className="text-xs font-semibold uppercase tracking-wide text-gray-500 mb-2">
                          Processes included
                        </h3>
                        <ul className="space-y-2">
                          {detail.processes.map((p) => (
                            <li
                              key={p.process_key}
                              className="rounded-lg border border-gray-100 bg-gray-50 px-3 py-2"
                            >
                              <p className="text-sm font-medium text-gray-900">{p.name}</p>
                              <p className="text-xs text-gray-500 mt-0.5">{p.description}</p>
                              <p className="text-xs font-mono text-gray-400 mt-1">{p.process_key}</p>
                            </li>
                          ))}
                        </ul>
                      </div>
                    )}

                    {detail.roles.length > 0 && (
                      <div>
                        <h3 className="text-xs font-semibold uppercase tracking-wide text-gray-500 mb-2">
                          Roles / skills
                        </h3>
                        <div className="flex flex-wrap gap-2">
                          {detail.roles.map((r) => (
                            <span
                              key={r.id}
                              className="inline-flex px-2 py-1 rounded-md bg-blue-50 text-blue-800 text-xs font-medium"
                            >
                              {r.label}
                            </span>
                          ))}
                        </div>
                      </div>
                    )}

                    {detail.available ? (
                      <div className="space-y-3 pt-2 border-t border-gray-100">
                        <label className="flex items-center gap-2 text-sm text-gray-700 cursor-pointer">
                          <input
                            type="checkbox"
                            checked={deployOnInstall}
                            onChange={(e) => setDeployOnInstall(e.target.checked)}
                            className="rounded border-gray-300"
                          />
                          Deploy immediately (otherwise save as draft to edit first)
                        </label>
                        <div>
                          <label className="block text-xs font-medium text-gray-500 mb-1">
                            Process key prefix (optional)
                          </label>
                          <input
                            type="text"
                            value={keyPrefix}
                            onChange={(e) => setKeyPrefix(e.target.value)}
                            placeholder="e.g. acme_"
                            className="w-full px-3 py-2 text-sm border border-gray-200 rounded-lg focus:outline-none focus:ring-2 focus:ring-blue-500"
                          />
                        </div>
                        <button
                          type="button"
                          disabled={installing}
                          onClick={() => void handleInstall(detail)}
                          className="w-full inline-flex items-center justify-center gap-2 px-4 py-2.5 bg-blue-600 text-white text-sm font-medium rounded-lg hover:bg-blue-700 disabled:opacity-50"
                        >
                          <ArrowDownTrayIcon className="w-4 h-4" />
                          {installing ? "Installing…" : "Install pack into my tenant"}
                        </button>
                        <p className="text-xs text-gray-400 text-center">
                          After install, open{" "}
                          <Link href="/modelling/definitions" className="text-blue-600 underline">
                            Process Definitions
                          </Link>{" "}
                          to edit and deploy.
                        </p>
                      </div>
                    ) : (
                      <p className="text-sm text-gray-500 bg-gray-50 rounded-lg p-3">
                        This vertical pack is on the roadmap. Telco / Fiber is available now as the
                        reference implementation.
                      </p>
                    )}
                  </>
                )}
              </div>
            </div>
          </div>
        )}
      </div>
    </AppShell>
  )
}
