"use client"

import React, { useEffect, useRef, useState } from 'react';
import dynamic from 'next/dynamic';
import { AppShell } from '@/components/app-shell';
import {
  BoltIcon,
  CheckCircleIcon,
  ClockIcon,
  DocumentPlusIcon,
  PencilIcon,
  PlayIcon,
  PlusIcon,
  TrashIcon,
} from '@heroicons/react/24/outline';
import {
  BpmnProcessDefinition,
  bpmnDefinitionApiService,
} from '@/services/processApi';
import { orderService } from '@/lib/order-service';
import { isBpmnDesignerOnly } from '@/lib/designer-mode';
import { useToast } from '@/hooks/use-toast';

const BpmnModelerComponent = dynamic(
  () => import('@/components/modelling/BpmnModeler'),
  {
    ssr: false,
    loading: () => (
      <div className="flex items-center justify-center h-96 text-gray-500">
        Loading BPMN Editor…
      </div>
    ),
  },
);

interface RunModalState {
  definitionId: string;
  processKey: string;
  taskCount: number;
}

export default function ProcessDefinitionsPage() {
  const { toast } = useToast();
  const [definitions, setDefinitions] = useState<BpmnProcessDefinition[]>([]);
  const [loading, setLoading] = useState(false);
  const [editingDef, setEditingDef] = useState<BpmnProcessDefinition | null>(null);
  const [editXml, setEditXml] = useState('');
  const [runModal, setRunModal] = useState<RunModalState | null>(null);
  const [orderId, setOrderId] = useState('');
  const [deploying, setDeploying] = useState<string | null>(null);
  const [running, setRunning] = useState(false);
  const [creatingOrderFor, setCreatingOrderFor] = useState<string | null>(null);
  const loaded = useRef(false);

  useEffect(() => {
    if (loaded.current) return;
    loaded.current = true;
    load();
  }, []);

  async function load() {
    setLoading(true);
    try {
      setDefinitions(await bpmnDefinitionApiService.list());
    } catch {
      toast({ title: 'Failed to load definitions', variant: 'destructive' });
    } finally {
      setLoading(false);
    }
  }

  async function handleDeploy(def: BpmnProcessDefinition) {
    setDeploying(def.id);
    try {
      const resp = await bpmnDefinitionApiService.deploy(def.id);
      toast({ title: `Deployed: ${resp.parsed_tasks.length} task(s) ready` });
      await load();
    } catch (e: unknown) {
      toast({ title: 'Deploy failed', description: String(e), variant: 'destructive' });
    } finally {
      setDeploying(null);
    }
  }

  async function handleDelete(def: BpmnProcessDefinition) {
    if (!confirm(`Delete "${def.name}"?`)) return;
    try {
      await bpmnDefinitionApiService.delete(def.id);
      toast({ title: 'Definition deleted' });
      await load();
    } catch (e: unknown) {
      toast({ title: 'Delete failed', description: String(e), variant: 'destructive' });
    }
  }

  async function handleSaveEdit(xml: string) {
    if (!editingDef) return;
    try {
      await bpmnDefinitionApiService.update(editingDef.id, { bpmn_xml: xml });
      toast({ title: 'Definition updated' });
      setEditingDef(null);
      await load();
    } catch (e: unknown) {
      toast({ title: 'Save failed', description: String(e), variant: 'destructive' });
    }
  }

  async function handleRun() {
    if (!runModal || !orderId.trim()) return;
    setRunning(true);
    try {
      const result = await bpmnDefinitionApiService.executeProcess({
        process_id: runModal.processKey,
        order_id: orderId.trim(),
        process_definition_id: runModal.definitionId,
        priority: 'medium',
        auto_assign_tasks: false,
      });
      toast({ title: `Process started — instance: ${result['process_instance_id']}` });
      setRunModal(null);
      setOrderId('');
    } catch (e: unknown) {
      toast({ title: 'Execution failed', description: String(e), variant: 'destructive' });
    } finally {
      setRunning(false);
    }
  }

  function demoPayloadForProcessKey(processKey: string): Record<string, unknown> {
    if (processKey === 'fiber_installation') {
      return {
        category: 'broadband',
        serviceType: 'fiber',
        serviceSubtype: 'installation',
        customer: 'Thornton Family',
        address: '42 Oak Lane, Springfield',
      };
    }
    const [head, ...rest] = processKey.split('_');
    return {
      category: head || processKey,
      serviceType: head || processKey,
      serviceSubtype: rest.join('_') || 'field',
    };
  }

  function orderDetailUrl(orderIdValue: string): string {
    if (isBpmnDesignerOnly()) {
      return `http://localhost:3000/orders/${orderIdValue}`;
    }
    return `/orders/${orderIdValue}`;
  }

  async function handleCreateMatchingWorkOrder(def: BpmnProcessDefinition) {
    setCreatingOrderFor(def.id);
    try {
      const order = await orderService.createOrder({
        external_id: `demo-${def.process_key}-${Date.now()}`,
        source: 'demo',
        description: `${def.name} — 42 Oak Lane, Springfield`,
        payload: demoPayloadForProcessKey(def.process_key),
        priority: 'high',
        customer_id: 'demo-customer-thornton',
        tenant_id: 'default',
      });
      const href = orderDetailUrl(order.id);
      toast({
        title: 'Work order created',
        description: `${def.parsed_tasks?.length ?? 0} BPMN task(s) applied. Opening order ${order.id}.`,
      });
      window.open(href, '_blank', 'noopener,noreferrer');
    } catch (e: unknown) {
      toast({
        title: 'Failed to create work order',
        description: String(e),
        variant: 'destructive',
      });
    } finally {
      setCreatingOrderFor(null);
    }
  }

  const statusBadge = (status: string) => {
    if (status === 'active') {
      return (
        <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-full text-xs font-medium bg-green-100 text-green-800">
          <CheckCircleIcon className="w-3 h-3" /> Active
        </span>
      );
    }
    return (
      <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-full text-xs font-medium bg-gray-100 text-gray-600">
        <ClockIcon className="w-3 h-3" /> Draft
      </span>
    );
  };

  if (editingDef) {
    return (
      <AppShell>
        <div className="p-4 space-y-3">
          <div className="flex items-center justify-between">
            <h1 className="text-lg font-semibold">Editing: {editingDef.name}</h1>
            <button
              onClick={() => setEditingDef(null)}
              className="text-sm text-gray-500 hover:text-gray-700 underline"
            >
              Cancel
            </button>
          </div>
          <BpmnModelerComponent
            initialXml={editXml}
            onSave={handleSaveEdit}
            onDirtyChange={() => {}}
            isDirty={false}
          />
        </div>
      </AppShell>
    );
  }

  return (
    <AppShell>
      <div className="p-6 max-w-5xl mx-auto space-y-6">
        <div className="flex items-center justify-between">
          <div>
            <h1 className="text-2xl font-bold text-gray-900">Process Definitions</h1>
            <p className="text-sm text-gray-500 mt-0.5">
              BPMN diagrams saved to the backend and available for execution.
              After Deploy, create a work order to auto-apply the task flow.
            </p>
          </div>
          <div className="flex items-center gap-2">
            <a
              href="/modelling/industry-packs"
              className="inline-flex items-center gap-2 px-4 py-2 border border-gray-300 text-gray-700 text-sm font-medium rounded-lg hover:bg-gray-50"
            >
              <BoltIcon className="w-4 h-4" /> Industry packs
            </a>
            <a
              href="/modelling/new-process"
              className="inline-flex items-center gap-2 px-4 py-2 bg-blue-600 text-white text-sm font-medium rounded-lg hover:bg-blue-700"
            >
              <PlusIcon className="w-4 h-4" /> New Definition
            </a>
          </div>
        </div>

        {loading && (
          <div className="text-center py-12 text-gray-400">Loading definitions…</div>
        )}

        {!loading && definitions.length === 0 && (
          <div className="text-center py-16 border-2 border-dashed border-gray-200 rounded-xl">
            <BoltIcon className="w-10 h-10 text-gray-300 mx-auto mb-3" />
            <p className="text-gray-500 font-medium">No process definitions yet</p>
            <p className="text-sm text-gray-400 mt-1">
              Install an industry pack or design a BPMN process from scratch.
            </p>
            <a
              href="/modelling/industry-packs"
              className="inline-flex items-center gap-2 mt-4 px-4 py-2 bg-blue-600 text-white text-sm font-medium rounded-lg hover:bg-blue-700"
            >
              Browse industry packs
            </a>
          </div>
        )}

        <div className="space-y-4">
          {definitions.map((def) => (
            <div
              key={def.id}
              className="bg-white border border-gray-200 rounded-xl p-5 shadow-sm hover:shadow-md transition-shadow"
            >
              <div className="flex items-start justify-between gap-4">
                <div className="flex-1 min-w-0">
                  <div className="flex items-center gap-3 flex-wrap">
                    <h2 className="text-base font-semibold text-gray-900 truncate">{def.name}</h2>
                    {statusBadge(def.status)}
                    <span className="text-xs text-gray-400">v{def.version}</span>
                  </div>
                  {def.description && (
                    <p className="text-sm text-gray-500 mt-1 truncate">{def.description}</p>
                  )}
                  <div className="flex items-center gap-4 mt-2 text-xs text-gray-400 flex-wrap">
                    <span>Key: <code className="bg-gray-100 px-1 rounded">{def.process_key}</code></span>
                    {def.parsed_tasks && (
                      <span>{def.parsed_tasks.length} task(s) parsed</span>
                    )}
                    {def.orchestration?.taskMaterialization === 'on_activation' && (
                      <span className="text-indigo-600">dynamic tasks</span>
                    )}
                    <span>Updated {new Date(def.updated_at).toLocaleDateString()}</span>
                  </div>
                </div>

                <div className="flex items-center gap-2 flex-shrink-0">
                  <button
                    onClick={() => {
                      setEditXml(def.bpmn_xml);
                      setEditingDef(def);
                    }}
                    className="p-2 rounded-lg text-gray-500 hover:bg-gray-100 hover:text-gray-700"
                    title="Edit in designer"
                  >
                    <PencilIcon className="w-4 h-4" />
                  </button>

                  <button
                    onClick={() => handleDeploy(def)}
                    disabled={deploying === def.id}
                    className="inline-flex items-center gap-1.5 px-3 py-1.5 text-sm font-medium rounded-lg border border-blue-300 text-blue-700 hover:bg-blue-50 disabled:opacity-50"
                    title="Parse tasks and mark active"
                  >
                    <BoltIcon className="w-3.5 h-3.5" />
                    {deploying === def.id ? 'Deploying…' : 'Deploy'}
                  </button>

                  {def.status === 'active' && (
                    <>
                      <button
                        onClick={() => handleCreateMatchingWorkOrder(def)}
                        disabled={creatingOrderFor === def.id}
                        className="inline-flex items-center gap-1.5 px-3 py-1.5 text-sm font-medium rounded-lg bg-green-600 text-white hover:bg-green-700 disabled:opacity-50"
                        title="Create a work order; the backend applies this BPMN automatically"
                      >
                        <DocumentPlusIcon className="w-3.5 h-3.5" />
                        {creatingOrderFor === def.id ? 'Creating…' : 'Create work order'}
                      </button>
                      <button
                        onClick={() =>
                          setRunModal({
                            definitionId: def.id,
                            processKey: def.process_key,
                            taskCount: def.parsed_tasks?.length ?? 0,
                          })
                        }
                        className="inline-flex items-center gap-1.5 px-3 py-1.5 text-sm font-medium rounded-lg border border-green-300 text-green-700 hover:bg-green-50"
                        title="Apply this process to an existing order ID"
                      >
                        <PlayIcon className="w-3.5 h-3.5" /> Run
                      </button>
                    </>
                  )}

                  <button
                    onClick={() => handleDelete(def)}
                    className="p-2 rounded-lg text-red-400 hover:bg-red-50 hover:text-red-600"
                    title="Delete definition"
                  >
                    <TrashIcon className="w-4 h-4" />
                  </button>
                </div>
              </div>

              {def.parsed_tasks && def.parsed_tasks.length > 0 && (
                <div className="mt-4 pt-3 border-t border-gray-100">
                  <p className="text-xs font-medium text-gray-500 mb-2">Task flow</p>
                  <div className="flex items-center gap-2 flex-wrap">
                    {def.parsed_tasks.map((t, i) => (
                      <React.Fragment key={String(t['bpmn_task_id'])}>
                        <span className="text-xs bg-blue-50 text-blue-700 px-2 py-1 rounded-md border border-blue-200">
                          {String(t['name'])}
                        </span>
                        {i < def.parsed_tasks!.length - 1 && (
                          <span className="text-gray-300 text-xs">→</span>
                        )}
                      </React.Fragment>
                    ))}
                  </div>
                </div>
              )}
            </div>
          ))}
        </div>
      </div>

      {runModal && (
        <div className="fixed inset-0 bg-black/50 flex items-center justify-center z-50">
          <div className="bg-white rounded-xl shadow-xl p-6 w-full max-w-md space-y-4">
            <h2 className="text-lg font-semibold">Run Process</h2>
            <p className="text-sm text-gray-500">
              This will start <strong>{runModal.taskCount}</strong> task(s) from the defined flow.
            </p>
            <div>
              <label className="block text-sm font-medium text-gray-700 mb-1">
                Order ID <span className="text-red-500">*</span>
              </label>
              <input
                type="text"
                value={orderId}
                onChange={(e) => setOrderId(e.target.value)}
                placeholder="e.g. order-123"
                className="w-full border border-gray-300 rounded-lg px-3 py-2 text-sm focus:outline-none focus:ring-2 focus:ring-blue-500"
              />
            </div>
            <div className="flex justify-end gap-3 pt-2">
              <button
                onClick={() => { setRunModal(null); setOrderId(''); }}
                className="px-4 py-2 text-sm text-gray-600 hover:text-gray-800"
              >
                Cancel
              </button>
              <button
                onClick={handleRun}
                disabled={!orderId.trim() || running}
                className="inline-flex items-center gap-2 px-4 py-2 bg-green-600 text-white text-sm font-medium rounded-lg hover:bg-green-700 disabled:opacity-50"
              >
                <PlayIcon className="w-4 h-4" />
                {running ? 'Starting…' : 'Start Process'}
              </button>
            </div>
          </div>
        </div>
      )}
    </AppShell>
  );
}
