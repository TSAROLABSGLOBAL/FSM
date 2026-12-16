'use client';

import { useState, useEffect } from 'react';
import { Plus, Trash2, GitBranch, AlertCircle, Loader2, FileJson, CheckCircle2, Edit2, Copy } from 'lucide-react';
import { processRulesService, ProcessRule } from '@/lib/process-rules-service';

export default function ProcessRulesPage() {
    const [rules, setRules] = useState<ProcessRule[]>([]);
    const [isLoading, setIsLoading] = useState(true);
    const [error, setError] = useState<string | null>(null);

    // Modal state
    const [isModalOpen, setIsModalOpen] = useState(false);
    const [isSubmitting, setIsSubmitting] = useState(false);
    const [editRuleId, setEditRuleId] = useState<string | null>(null);
    const [ruleToDelete, setRuleToDelete] = useState<string | null>(null);
    const [isDeleting, setIsDeleting] = useState(false);

    // Form state
    const [name, setName] = useState('');
    const [orderType, setOrderType] = useState('');
    const [description, setDescription] = useState('');
    const [rawPayload, setRawPayload] = useState('');
    const [parsedPayload, setParsedPayload] = useState<any>(null);
    const [isParsing, setIsParsing] = useState(false);

    // Mapping state
    const [tasksArrayPath, setTasksArrayPath] = useState('');
    const [taskNamePath, setTaskNamePath] = useState('');
    const [taskTypePath, setTaskTypePath] = useState('');
    const [taskSkillsPath, setTaskSkillsPath] = useState('');
    const [taskLocationPath, setTaskLocationPath] = useState('');

    const fetchRules = async () => {
        try {
            setIsLoading(true);
            const data = await processRulesService.getProcessRules();
            setRules(data);
            setError(null);
        } catch (err: any) {
            setError(err.message || 'Failed to fetch process rules');
        } finally {
            setIsLoading(false);
        }
    };

    useEffect(() => {
        fetchRules();
    }, []);

    const resetForm = () => {
        setEditRuleId(null);
        setName('');
        setOrderType('');
        setDescription('');
        setRawPayload('');
        setParsedPayload(null);
        setTasksArrayPath('');
        setTaskNamePath('');
        setTaskTypePath('');
        setTaskSkillsPath('');
        setTaskLocationPath('');
    };

    const handleParsePayload = async () => {
        if (!rawPayload.trim()) return;
        try {
            setIsParsing(true);
            const data = await processRulesService.parsePayload(rawPayload);
            setParsedPayload(data);
        } catch (err: any) {
            alert(`Failed to parse payload: ${err.message}`);
            setParsedPayload(null);
        } finally {
            setIsParsing(false);
        }
    }

    const handleSaveRule = async (e: React.FormEvent) => {
        e.preventDefault();
        if (!name.trim() || !orderType.trim() || !tasksArrayPath.trim() || !taskNamePath.trim()) return;

        try {
            setIsSubmitting(true);
            const dataToSave = {
                name: name.trim(),
                order_type: orderType.trim(),
                description: description.trim(),
                example_payload: parsedPayload,
                tasks_array_path: tasksArrayPath.trim(),
                task_name_path: taskNamePath.trim(),
                task_type_path: taskTypePath.trim() || undefined,
                task_skills_path: taskSkillsPath.trim() || undefined,
                task_location_path: taskLocationPath.trim() || undefined,
                is_active: true
            };

            if (editRuleId) {
                await processRulesService.updateProcessRule(editRuleId, dataToSave);
            } else {
                await processRulesService.createProcessRule(dataToSave);
            }

            setIsModalOpen(false);
            resetForm();
            await fetchRules();
        } catch (err: any) {
            alert(`Failed to save rule: ${err.message}`);
        } finally {
            setIsSubmitting(false);
        }
    };

    const handleEditRule = (rule: ProcessRule) => {
        setEditRuleId(rule.id);
        setName(rule.name || '');
        setOrderType(rule.order_type || '');
        setDescription(rule.description || '');

        if (rule.example_payload) {
            setParsedPayload(rule.example_payload);
            setRawPayload(JSON.stringify(rule.example_payload, null, 2));
        } else {
            setParsedPayload(null);
            setRawPayload('');
        }

        setTasksArrayPath(rule.tasks_array_path || '');
        setTaskNamePath(rule.task_name_path || '');
        setTaskTypePath(rule.task_type_path || '');
        setTaskSkillsPath(rule.task_skills_path || '');
        setTaskLocationPath(rule.task_location_path || '');

        setIsModalOpen(true);
    };

    const handleDeleteRule = async () => {
        if (!ruleToDelete) return;

        try {
            setIsDeleting(true);
            await processRulesService.deleteProcessRule(ruleToDelete);
            setRules(rules.filter(r => r.id !== ruleToDelete));
            setRuleToDelete(null);
        } catch (err: any) {
            alert(`Failed to delete rule: ${err.message}`);
            await fetchRules();
        } finally {
            setIsDeleting(false);
        }
    };

    const handleCopyRule = async (rule: ProcessRule) => {

        try {
            const copyData = {
                name: `${rule.name || 'Rule'}_copy`,
                order_type: rule.order_type || '',
                description: rule.description || '',
                example_payload: rule.example_payload,
                tasks_array_path: rule.tasks_array_path || '',
                task_name_path: rule.task_name_path || '',
                task_type_path: rule.task_type_path || undefined,
                task_skills_path: rule.task_skills_path || undefined,
                task_location_path: rule.task_location_path || undefined,
                is_active: true
            };

            await processRulesService.createProcessRule(copyData);
            await fetchRules();
        } catch (err: any) {
            alert(`Failed to copy rule: ${err.message}`);
        }
    };

    return (
        <div className="space-y-6 animate-fade-in-delay-200">

            {/* Header section */}
            <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
                <div>
                    <h2 className="text-xl font-semibold text-foreground flex items-center gap-2">
                        <GitBranch className="h-5 w-5 text-primary" />
                        Dynamic Order Mapping Configurator
                    </h2>
                    <p className="text-sm text-muted-foreground mt-1">
                        Map incoming external JSON/XML fields dynamically to internal Process and Tasks structures.
                    </p>
                </div>
                <button
                    onClick={() => { resetForm(); setIsModalOpen(true); }}
                    className="inline-flex items-center justify-center rounded-md text-sm font-medium transition-colors focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-ring bg-primary text-primary-foreground shadow hover:bg-primary/90 h-9 px-4 py-2"
                >
                    <Plus className="h-4 w-4 mr-2" />
                    New Mapping Rule
                </button>
            </div>

            {/* Error State */}
            {error && (
                <div className="bg-destructive/10 border border-destructive/20 text-destructive rounded-lg flex items-center p-4">
                    <AlertCircle className="h-5 w-5 mr-3 shrink-0" />
                    <p className="text-sm font-medium">{error}</p>
                    <button onClick={fetchRules} className="ml-auto text-sm underline hover:text-destructive/80">
                        Retry
                    </button>
                </div>
            )}

            {/* Loading State */}
            {isLoading && !error && (
                <div className="flex flex-col items-center justify-center p-12 bg-card rounded-lg border border-border">
                    <Loader2 className="h-8 w-8 animate-spin text-muted-foreground mb-4" />
                    <p className="text-sm text-muted-foreground">Loading mapping rules...</p>
                </div>
            )}

            {/* Rules Table */}
            {!isLoading && !error && rules.length > 0 && (
                <div className="border border-border rounded-lg bg-card overflow-hidden shadow-sm">
                    <div className="overflow-x-auto">
                        <table className="w-full text-sm text-left">
                            <thead className="bg-muted/50 text-muted-foreground border-b border-border">
                                <tr>
                                    <th className="px-6 py-3 font-medium">Rule Name</th>
                                    <th className="px-6 py-3 font-medium">Category / Order Type</th>
                                    <th className="px-6 py-3 font-medium">Tasks Array Path</th>
                                    <th className="px-6 py-3 font-medium text-right">Actions</th>
                                </tr>
                            </thead>
                            <tbody className="divide-y divide-border">
                                {rules.map((rule) => (
                                    <tr key={rule.id} className="hover:bg-muted/50 transition-colors">
                                        <td className="px-6 py-4 font-medium text-foreground">
                                            {rule.name}
                                        </td>
                                        <td className="px-6 py-4">
                                            <code className="bg-muted px-2 py-1 rounded text-xs text-primary">{rule.order_type}</code>
                                        </td>
                                        <td className="px-6 py-4 font-mono text-xs text-muted-foreground">
                                            {rule.tasks_array_path}
                                        </td>
                                        <td className="px-6 py-4 text-right space-x-2">
                                            <button
                                                onClick={() => handleCopyRule(rule)}
                                                className="text-muted-foreground hover:text-amber-600 transition-colors p-2 rounded-md hover:bg-amber-600/10"
                                                title="Duplicate mapping rule"
                                            >
                                                <Copy className="h-4 w-4" />
                                            </button>
                                            <button
                                                onClick={() => handleEditRule(rule)}
                                                className="text-muted-foreground hover:text-primary transition-colors p-2 rounded-md hover:bg-primary/10"
                                                title="Edit mapping rule"
                                            >
                                                <Edit2 className="h-4 w-4" />
                                            </button>
                                            <button
                                                onClick={() => setRuleToDelete(rule.id)}
                                                className="text-muted-foreground hover:text-destructive transition-colors p-2 rounded-md hover:bg-destructive/10"
                                                title="Delete mapping rule"
                                            >
                                                <Trash2 className="h-4 w-4" />
                                            </button>
                                        </td>
                                    </tr>
                                ))}
                            </tbody>
                        </table>
                    </div>
                </div>
            )}

            {/* Empty State */}
            {!isLoading && !error && rules.length === 0 && (
                <div className="flex flex-col items-center justify-center p-16 bg-card rounded-lg border border-border border-dashed text-center">
                    <FileJson className="h-12 w-12 text-muted-foreground/50 mb-4" />
                    <h3 className="text-lg font-medium text-foreground mb-1">No mapping rules configured</h3>
                    <p className="text-sm text-muted-foreground max-w-md mb-6 leading-relaxed">
                        To process dynamic external orders, instruct the engine on how to extract tasks and their properties by defining JSON path mappings.
                    </p>
                    <button
                        onClick={() => { resetForm(); setIsModalOpen(true); }}
                        className="inline-flex items-center justify-center rounded-md text-sm font-medium transition-colors focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-ring bg-secondary text-secondary-foreground shadow-sm hover:bg-secondary/80 h-9 px-4 py-2"
                    >
                        <Plus className="h-4 w-4 mr-2" />
                        Create First Mapping
                    </button>
                </div>
            )}

            {/* Create Modal overlay */}
            {isModalOpen && (
                <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/60 backdrop-blur-sm p-4 animate-in fade-in duration-200">
                    <div className="bg-card w-full max-w-4xl max-h-[90vh] overflow-hidden rounded-xl shadow-xl border border-border flex flex-col animate-in zoom-in-95 duration-200">
                        <div className="px-6 py-4 border-b border-border bg-muted/30 shrink-0">
                            <h3 className="text-xl font-semibold text-foreground">{editRuleId ? 'Edit Payload Mapping' : 'Configure Payload Mapping'}</h3>
                            <p className="text-sm text-muted-foreground">Extract structured processes and tasks from dynamic custom payloads.</p>
                        </div>

                        <div className="flex-1 overflow-y-auto overflow-x-hidden">
                            <form id="mapping-form" onSubmit={handleSaveRule} className="p-6 grid grid-cols-1 md:grid-cols-2 gap-8">

                                {/* Left Column: Rule Info & Sample Payload */}
                                <div className="space-y-6">
                                    <div className="space-y-4">
                                        <div>
                                            <h4 className="text-sm font-semibold mb-3 flex items-center text-primary">
                                                <div className="w-5 h-5 rounded-full bg-primary/20 flex items-center justify-center mr-2 text-xs">1</div>
                                                Rule Identifier
                                            </h4>
                                            <div className="space-y-3">
                                                <div>
                                                    <label className="text-xs font-medium text-muted-foreground">Rule Name</label>
                                                    <input required value={name} onChange={e => setName(e.target.value)} placeholder="e.g. Fiber Installation XML Parser" className="flex h-9 w-full rounded-md border border-input bg-background px-3 py-1 text-sm shadow-sm transition-colors focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-ring" />
                                                </div>
                                                <div>
                                                    <label className="text-xs font-medium text-muted-foreground">Order Category (Matcher)</label>
                                                    <input required value={orderType} onChange={e => setOrderType(e.target.value)} placeholder="e.g. FIBER_SERVICE_INSTALL" className="flex h-9 w-full rounded-md border border-input bg-background px-3 py-1 text-sm shadow-sm transition-colors focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-ring" />
                                                </div>
                                            </div>
                                        </div>

                                        <div className="pt-4 border-t border-border">
                                            <h4 className="text-sm font-semibold mb-3 flex items-center text-primary">
                                                <div className="w-5 h-5 rounded-full bg-primary/20 flex items-center justify-center mr-2 text-xs">2</div>
                                                Sample Payload (XML/JSON)
                                            </h4>
                                            <div className="space-y-3">
                                                <textarea
                                                    value={rawPayload}
                                                    onChange={e => setRawPayload(e.target.value)}
                                                    placeholder="Paste sample JSON or XML payload here..."
                                                    className="flex min-h-[150px] w-full rounded-md border border-input bg-background px-3 py-2 text-sm shadow-sm placeholder:text-muted-foreground focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-ring font-mono text-xs"
                                                />
                                                <button
                                                    type="button"
                                                    onClick={handleParsePayload}
                                                    disabled={!rawPayload || isParsing}
                                                    className="w-full inline-flex items-center justify-center rounded-md text-xs font-medium transition-colors bg-secondary text-secondary-foreground shadow-sm hover:bg-secondary/80 h-8 px-4"
                                                >
                                                    {isParsing ? <Loader2 className="h-3 w-3 animate-spin mr-2" /> : null}
                                                    {isParsing ? 'Parsing...' : 'Parse Schema'}
                                                </button>

                                                {parsedPayload && (
                                                    <div className="mt-2 rounded-md bg-muted p-2 max-h-[200px] overflow-auto border border-border">
                                                        <div className="flex items-center text-xs text-green-500 font-medium mb-1"><CheckCircle2 className="w-3 h-3 mr-1" /> Valid Payload Stucture</div>
                                                        <pre className="text-[10px] text-muted-foreground font-mono">
                                                            {JSON.stringify(parsedPayload, null, 2)}
                                                        </pre>
                                                    </div>
                                                )}
                                            </div>
                                        </div>
                                    </div>
                                </div>

                                {/* Right Column: JSON Path Field Mappings */}
                                <div className="space-y-4">
                                    <h4 className="text-sm font-semibold mb-3 flex items-center text-primary">
                                        <div className="w-5 h-5 rounded-full bg-primary/20 flex items-center justify-center mr-2 text-xs">3</div>
                                        JSON Path Mapping
                                    </h4>
                                    <p className="text-xs text-muted-foreground mb-4">Define how the system extracts tasks from the payload structure using python JSONPath notation (e.g. <code>payload.order.tasks</code>).</p>

                                    <div className="space-y-4 bg-muted/40 p-4 rounded-lg border border-border">
                                        <div>
                                            <label className="text-xs font-medium text-foreground">Tasks Array Path *</label>
                                            <input required value={tasksArrayPath} onChange={e => setTasksArrayPath(e.target.value)} placeholder="e.g. order.tasks.item" className="flex h-9 w-full rounded-md border border-input bg-background px-3 py-1 text-sm shadow-sm transition-colors focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-ring font-mono" />
                                            <p className="text-[10px] text-muted-foreground mt-1">Path to the array of tasks in the parsed structure.</p>
                                        </div>

                                        <div className="pt-3 border-t border-border">
                                            <p className="text-xs font-medium text-muted-foreground mb-3">Paths relative to each task item:</p>
                                            <div className="space-y-3">
                                                <div>
                                                    <label className="text-xs text-foreground">Task Name *</label>
                                                    <input required value={taskNamePath} onChange={e => setTaskNamePath(e.target.value)} placeholder="e.g. taskName" className="flex h-8 w-full rounded-md border border-input bg-background px-3 py-1 text-xs shadow-sm transition-colors focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-ring font-mono" />
                                                </div>
                                                <div>
                                                    <label className="text-xs text-foreground">Task Type</label>
                                                    <input value={taskTypePath} onChange={e => setTaskTypePath(e.target.value)} placeholder="e.g. type" className="flex h-8 w-full rounded-md border border-input bg-background px-3 py-1 text-xs shadow-sm transition-colors focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-ring font-mono" />
                                                </div>
                                                <div>
                                                    <label className="text-xs text-foreground">Required Skills</label>
                                                    <input value={taskSkillsPath} onChange={e => setTaskSkillsPath(e.target.value)} placeholder="e.g. configuration.skills" className="flex h-8 w-full rounded-md border border-input bg-background px-3 py-1 text-xs shadow-sm transition-colors focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-ring font-mono" />
                                                </div>
                                                <div>
                                                    <label className="text-xs text-foreground">Location Data</label>
                                                    <input value={taskLocationPath} onChange={e => setTaskLocationPath(e.target.value)} placeholder="e.g. siteDetails.location" className="flex h-8 w-full rounded-md border border-input bg-background px-3 py-1 text-xs shadow-sm transition-colors focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-ring font-mono" />
                                                </div>
                                            </div>
                                        </div>
                                    </div>
                                </div>
                            </form>
                        </div>

                        <div className="px-6 py-4 border-t border-border bg-muted/30 shrink-0 flex justify-end gap-3">
                            <button
                                type="button"
                                onClick={() => setIsModalOpen(false)}
                                disabled={isSubmitting}
                                className="inline-flex items-center justify-center rounded-md text-sm font-medium transition-colors focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-ring border border-input bg-background shadow-sm hover:bg-accent hover:text-accent-foreground h-9 px-4 py-2"
                            >
                                Cancel
                            </button>
                            <button
                                type="submit"
                                form="mapping-form"
                                disabled={isSubmitting || !name || !orderType || !tasksArrayPath || !taskNamePath}
                                className="inline-flex items-center justify-center rounded-md text-sm font-medium transition-colors focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-ring bg-primary text-primary-foreground shadow hover:bg-primary/90 h-9 px-4 py-2"
                            >
                                {isSubmitting ? <Loader2 className="h-4 w-4 animate-spin mr-2" /> : null}
                                {editRuleId ? 'Save Changes' : 'Save Mapping Configuration'}
                            </button>
                        </div>
                    </div>
                </div>
            )}

            {/* Custom Delete Confirmation Modal */}
            {ruleToDelete && (
                <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/60 backdrop-blur-sm p-4 animate-in fade-in duration-200">
                    <div className="bg-card w-full max-w-md overflow-hidden rounded-xl shadow-xl border border-border flex flex-col animate-in zoom-in-95 duration-200">
                        <div className="p-6">
                            <h3 className="text-xl font-semibold text-foreground mb-2 flex items-center text-destructive">
                                <AlertCircle className="w-5 h-5 mr-2" /> Delete Configuration
                            </h3>
                            <p className="text-sm text-muted-foreground mb-6">
                                Are you sure you want to permanently delete this mapping? This action cannot be undone.
                            </p>
                            <div className="flex justify-end gap-3">
                                <button
                                    type="button"
                                    onClick={() => setRuleToDelete(null)}
                                    disabled={isDeleting}
                                    className="inline-flex items-center justify-center rounded-md text-sm font-medium transition-colors focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-ring border border-input bg-background shadow-sm hover:bg-accent hover:text-accent-foreground h-9 px-4 py-2"
                                >
                                    Cancel
                                </button>
                                <button
                                    type="button"
                                    onClick={handleDeleteRule}
                                    disabled={isDeleting}
                                    className="inline-flex items-center justify-center rounded-md text-sm font-medium transition-colors focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-ring bg-destructive text-white shadow hover:bg-destructive/90 h-9 px-4 py-2"
                                >
                                    {isDeleting ? <Loader2 className="h-4 w-4 animate-spin mr-2" /> : <Trash2 className="h-4 w-4 mr-2" />}
                                    Delete Mapping
                                </button>
                            </div>
                        </div>
                    </div>
                </div>
            )}

        </div>
    );
}
