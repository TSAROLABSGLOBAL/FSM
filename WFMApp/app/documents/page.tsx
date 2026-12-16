"use client";

import React, { useState, useEffect, useCallback, type ReactNode } from 'react';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card';
import { Badge } from '@/components/ui/badge';
import { Tabs, TabsContent, TabsList, TabsTrigger } from '@/components/ui/tabs';
import {
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from '@/components/ui/table';
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogHeader,
  DialogTitle,
  DialogTrigger,
} from '@/components/ui/dialog';
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from '@/components/ui/select';
import { Label } from '@/components/ui/label';
import {
  FileText,
  Search,
  RefreshCw,
  Download,
  Eye,
  Upload,
  Filter,
  ExternalLink,
  Settings,
  CheckCircle2,
  Clock,
  XCircle,
  AlertCircle,
} from 'lucide-react';
import { ProtectedRoute } from '@/components/protected-route';
import AppShell from '@/components/app-shell';
import { useAuth } from '@/contexts/auth-context';
import { useToast } from '@/hooks/use-toast';
import {
  paperlessService,
  type PaperlessDocument,
  type PaperlessTag,
  type PaperlessDocumentType,
} from '@/lib/paperless-service';
import { vendorService, type Vendor } from '@/lib/vendor-service';
import { API_CONFIG } from '@/lib/api';

function getLifecycleColor(state: string): string {
  switch (state.toLowerCase()) {
    case 'draft':
      return 'bg-gray-500';
    case 'submitted':
      return 'bg-yellow-500';
    case 'approved':
      return 'bg-green-500';
    case 'rejected':
      return 'bg-red-500';
    case 'superseded':
      return 'bg-purple-500';
    default:
      return 'bg-gray-400';
  }
}

function getLifecycleIcon(state: string): ReactNode {
  switch (state.toLowerCase()) {
    case 'draft':
      return <Clock className="w-4 h-4" />;
    case 'submitted':
      return <AlertCircle className="w-4 h-4" />;
    case 'approved':
      return <CheckCircle2 className="w-4 h-4" />;
    case 'rejected':
      return <XCircle className="w-4 h-4" />;
    default:
      return <FileText className="w-4 h-4" />;
  }
}

interface DocumentWithMeta extends PaperlessDocument {
  lifecycleState?: string;
  tagObjects?: PaperlessTag[];
  documentTypeName?: string;
}

const PAPERLESS_UI_SESSION_USER = 'paperless_ui_username';
const PAPERLESS_UI_SESSION_PASS = 'paperless_ui_password';

const PaperlessConfigDialog = ({
  open,
  onOpenChange,
  onConnect,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  onConnect: (username: string, password: string) => Promise<void>;
}) => {
  const [username, setUsername] = useState('admin');
  const [password, setPassword] = useState('');
  const [loading, setLoading] = useState(false);
  const [useForOpenPaperless, setUseForOpenPaperless] = useState(false);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setLoading(true);
    try {
      await onConnect(username, password);
      if (useForOpenPaperless && typeof sessionStorage !== 'undefined') {
        sessionStorage.setItem(PAPERLESS_UI_SESSION_USER, username);
        sessionStorage.setItem(PAPERLESS_UI_SESSION_PASS, password);
      }
      onOpenChange(false);
    } catch (error) {
      console.error('Connection failed:', error);
    } finally {
      setLoading(false);
    }
  };

  return (
    <DialogContent>
      <DialogHeader>
        <DialogTitle>Connect to Paperless-ngx</DialogTitle>
        <DialogDescription>
          Enter credentials to connect to the document management system
        </DialogDescription>
      </DialogHeader>
      <form onSubmit={handleSubmit} className="space-y-4">
        <div className="space-y-2">
          <Label htmlFor="username">Username</Label>
          <Input
            id="username"
            value={username}
            onChange={(e) => setUsername(e.target.value)}
            placeholder="admin"
          />
        </div>
        <div className="space-y-2">
          <Label htmlFor="password">Password</Label>
          <Input
            id="password"
            type="password"
            value={password}
            onChange={(e) => setPassword(e.target.value)}
            placeholder="Password"
          />
        </div>
        {/* Session-only options for 'Open Paperless' removed; we no longer expose that link in the UI. */}
        <div className="flex justify-end gap-2">
          <Button type="button" variant="outline" onClick={() => onOpenChange(false)}>
            Cancel
          </Button>
          <Button type="submit" disabled={loading}>
            {loading ? 'Connecting...' : 'Connect'}
          </Button>
        </div>
      </form>
    </DialogContent>
  );
};

const getAvailableTransitions = (state: string): string[] => {
  const transitions: Record<string, string[]> = {
    'draft': ['submitted'],
    'submitted': ['approved', 'rejected', 'draft'],
    'approved': ['superseded'],
    'rejected': ['draft'],
    'superseded': [],
  };
  const normalized = state.toLowerCase().replace('lifecycle-', '');
  return transitions[normalized] || [];
};

const getActionLabel = (action: string) => {
  switch (action) {
    case 'submitted': return 'Submit for Approval';
    case 'approved': return 'Approve';
    case 'rejected': return 'Reject';
    case 'draft': return 'Revert to Draft';
    case 'superseded': return 'Mark as Superseded';
    default: return action;
  }
};

const getActionVariant = (action: string): 'default' | 'destructive' | 'outline' => {
  switch (action) {
    case 'approved': return 'default';
    case 'rejected': return 'destructive';
    default: return 'outline';
  }
};

const DocumentPreviewDialogContent = ({
  document,
  onOpenChange,
  onWorkflowAction,
}: {
  document: DocumentWithMeta;
  onOpenChange: (open: boolean) => void;
  onWorkflowAction: (action: string) => void;
}) => {
  const [notes, setNotes] = useState<Array<{ id: number; note: string; created: string }>>([]);
  const [loadingNotes, setLoadingNotes] = useState(false);

  useEffect(() => {
    setLoadingNotes(true);
    paperlessService.getDocumentNotes(document.id)
      .then(setNotes)
      .catch(console.error)
      .finally(() => setLoadingNotes(false));
  }, [document.id]);

  const currentState = document.lifecycleState?.toLowerCase() || 'draft';
  const availableActions = getAvailableTransitions(currentState);

  return (
    <DialogContent className="max-w-3xl max-h-[90vh] overflow-y-auto">
      <DialogHeader>
        <DialogTitle>{document.title}</DialogTitle>
        <DialogDescription>
          {document.original_file_name} • Added {new Date(document.added).toLocaleDateString()}
        </DialogDescription>
      </DialogHeader>
      <div className="space-y-6">
        {/* Status badges */}
        <div className="flex gap-2 flex-wrap items-center">
          {document.lifecycleState && (
            <Badge className={getLifecycleColor(document.lifecycleState)}>
              {getLifecycleIcon(document.lifecycleState)}
              <span className="ml-1">{document.lifecycleState}</span>
            </Badge>
          )}
          {document.documentTypeName && (
            <Badge variant="outline">{document.documentTypeName}</Badge>
          )}
        </div>

        {/* Workflow Actions */}
        {availableActions.length > 0 && (
          <Card className="border-blue-200 bg-blue-50/50">
            <CardHeader className="pb-3">
              <CardTitle className="text-sm font-medium flex items-center gap-2">
                <Settings className="w-4 h-4" />
                Workflow Actions
              </CardTitle>
            </CardHeader>
            <CardContent className="pt-0">
              <div className="flex flex-wrap gap-2">
                {availableActions.map((action) => (
                  <Button
                    key={action}
                    variant={getActionVariant(action)}
                    size="sm"
                    onClick={() => onWorkflowAction(action)}
                  >
                    {action === 'approved' && <CheckCircle2 className="w-4 h-4 mr-1" />}
                    {action === 'rejected' && <XCircle className="w-4 h-4 mr-1" />}
                    {action === 'submitted' && <Upload className="w-4 h-4 mr-1" />}
                    {getActionLabel(action)}
                  </Button>
                ))}
              </div>
            </CardContent>
          </Card>
        )}

        {/* Document info card (no external links) */}
        <Card>
          <CardContent className="pt-6">
            <div className="flex items-center justify-center py-6">
              <div className="text-center">
                <FileText className="w-12 h-12 mx-auto text-muted-foreground mb-3" />
                <p className="text-lg font-medium mb-2">{document.original_file_name}</p>
              </div>
            </div>
          </CardContent>
        </Card>

        {/* Tags section */}
        {document.tagObjects && document.tagObjects.length > 0 && (
          <div>
            <p className="text-sm font-medium mb-2">Tags</p>
            <div className="flex flex-wrap gap-2">
              {document.tagObjects.map((tag) => (
                <Badge
                  key={tag.id}
                  variant="secondary"
                  style={{ backgroundColor: tag.color, color: tag.text_color }}
                >
                  {tag.name}
                </Badge>
              ))}
            </div>
          </div>
        )}

        {/* Notes/History section */}
        <div>
          <p className="text-sm font-medium mb-2">Activity History</p>
          <Card>
            <CardContent className="pt-4">
              {loadingNotes ? (
                <p className="text-sm text-muted-foreground">Loading history...</p>
              ) : notes.length > 0 ? (
                <div className="space-y-3 max-h-40 overflow-y-auto">
                  {notes.map((note) => (
                    <div key={note.id} className="text-sm border-l-2 border-blue-300 pl-3">
                      <p className="text-muted-foreground text-xs">
                        {new Date(note.created).toLocaleString()}
                      </p>
                      <p>{note.note}</p>
                    </div>
                  ))}
                </div>
              ) : (
                <p className="text-sm text-muted-foreground">No activity history yet.</p>
              )}
            </CardContent>
          </Card>
        </div>

        <div className="flex justify-end gap-2 pt-4 border-t">
          <Button variant="outline" onClick={() => onOpenChange(false)}>
            Close
          </Button>
        </div>
      </div>
    </DialogContent>
  );
};

const DocumentsPage = () => {
  const { user, isLoading: authLoading } = useAuth();
  const { toast } = useToast();

  const [documents, setDocuments] = useState<DocumentWithMeta[]>([]);
  const [tags, setTags] = useState<PaperlessTag[]>([]);
  const [documentTypes, setDocumentTypes] = useState<PaperlessDocumentType[]>([]);
  const [vendors, setVendors] = useState<Vendor[]>([]);
  
  const [loading, setLoading] = useState(true);
  const [connected, setConnected] = useState(false);
  const [error, setError] = useState<string | null>(null);
  
  const [searchTerm, setSearchTerm] = useState('');
  const [filterVendor, setFilterVendor] = useState<string>('all');
  const [filterType, setFilterType] = useState<string>('all');
  const [filterStatus, setFilterStatus] = useState<string>('all');
  
  const [configDialogOpen, setConfigDialogOpen] = useState(false);
  const [previewDocument, setPreviewDocument] = useState<DocumentWithMeta | null>(null);
  const [previewDialogOpen, setPreviewDialogOpen] = useState(false);
  
  const [workflowDialogOpen, setWorkflowDialogOpen] = useState(false);
  const [selectedWorkflowAction, setSelectedWorkflowAction] = useState<string | null>(null);
  const [workflowComment, setWorkflowComment] = useState('');
  const [workflowLoading, setWorkflowLoading] = useState(false);

  /** Shown when not connected: which step failed and why (helps debug cloud vs local). */
  const [connectionDiagnostic, setConnectionDiagnostic] = useState<{
    step: string;
    status?: number;
    message?: string;
  } | null>(null);

  const checkConnection = useCallback(async () => {
    const token = localStorage.getItem('paperless_token');
    if (token) {
      paperlessService.setToken(token);
      try {
        await paperlessService.getDocuments();
        setConnected(true);
        return true;
      } catch {
        localStorage.removeItem('paperless_token');
        setConnected(false);
        return false;
      }
    }
    return false;
  }, []);

  const fetchData = useCallback(async () => {
    if (!connected) return;
    
    setLoading(true);
    setError(null);
    
    try {
      const [docsResponse, tagsResponse, typesResponse, vendorsData] = await Promise.all([
        paperlessService.getDocuments(),
        paperlessService.getTags(),
        paperlessService.getDocumentTypes(),
        vendorService.getVendors().catch(() => []),
      ]);

      const tagsList = Array.isArray(tagsResponse?.results) ? tagsResponse.results : [];
      const typesList = Array.isArray(typesResponse?.results) ? typesResponse.results : [];
      const docsList = Array.isArray(docsResponse?.results) ? docsResponse.results : [];

      setTags(tagsList);
      setDocumentTypes(typesList);
      setVendors(Array.isArray(vendorsData) ? vendorsData : []);

      const enrichedDocs: DocumentWithMeta[] = docsList.map((doc) => {
        const docTags = tagsList.filter((t) => doc.tags.includes(t.id));
        const docType = typesList.find((t) => t.id === doc.document_type);
        
        return {
          ...doc,
          tagObjects: docTags,
          lifecycleState: paperlessService.getLifecycleState(docTags),
          documentTypeName: docType?.name,
        };
      });

      setDocuments(enrichedDocs);
    } catch (err) {
      console.error('Failed to fetch documents:', err);
      setError(err instanceof Error ? err.message : 'Failed to fetch documents');
    } finally {
      setLoading(false);
    }
  }, [connected]);

  const handleConnect = async (username: string, password: string) => {
    try {
      await paperlessService.authenticate(username, password);
      setConnected(true);
      toast({ title: 'Connected', description: 'Successfully connected to Paperless-ngx' });
      fetchData();
    } catch (error) {
      toast({
        title: 'Connection Failed',
        description: 'Could not connect to Paperless-ngx. Check credentials.',
        variant: 'destructive',
      });
      throw error;
    }
  };

  const handleOpenWorkflowDialog = (action: string) => {
    setSelectedWorkflowAction(action);
    setWorkflowComment('');
    setWorkflowDialogOpen(true);
  };

  const handleWorkflowAction = useCallback(async (action: string, comment: string) => {
    if (!previewDocument) return;
    
    const fullName = `${user?.first_name ?? ''} ${user?.last_name ?? ''}`.trim();
    const userName = fullName || user?.username || user?.email || 'Admin';
    
    try {
      switch (action) {
        case 'submitted':
          await paperlessService.submitForApproval(previewDocument.id, comment || undefined);
          toast({ title: 'Document Submitted', description: 'Document has been submitted for approval.' });
          break;
        case 'approved':
          await paperlessService.approveDocument(previewDocument.id, userName, comment || undefined);
          toast({ title: 'Document Approved', description: 'Document has been approved.' });
          break;
        case 'rejected':
          await paperlessService.rejectDocument(previewDocument.id, userName, comment);
          toast({ title: 'Document Rejected', description: 'Document has been rejected.', variant: 'destructive' });
          break;
        case 'draft':
          await paperlessService.revertToDraft(previewDocument.id, comment || undefined);
          toast({ title: 'Reverted to Draft', description: 'Document has been reverted to draft status.' });
          break;
        case 'superseded':
          await paperlessService.changeDocumentLifecycle(previewDocument.id, 'superseded', comment || undefined);
          toast({ title: 'Document Superseded', description: 'Document has been marked as superseded.' });
          break;
      }
      
      fetchData();
      setWorkflowDialogOpen(false);
      setPreviewDialogOpen(false);
    } catch (error) {
      console.error('Workflow action failed:', error);
      toast({
        title: 'Action Failed',
        description: 'Could not perform the workflow action. Please try again.',
        variant: 'destructive',
      });
      throw error;
    }
  }, [previewDocument, user, toast, fetchData]);

  const handleConfirmWorkflowAction = async () => {
    if (!selectedWorkflowAction) return;
    setWorkflowLoading(true);
    try {
      await handleWorkflowAction(selectedWorkflowAction, workflowComment);
    } finally {
      setWorkflowLoading(false);
    }
  };

  useEffect(() => {
    const init = async () => {
      setConnectionDiagnostic(null);

      // 1) Already have a valid token in localStorage
      const isConnected = await checkConnection();
      if (isConnected) {
        fetchData();
        return;
      }

      // 2) Try NEXT_PUBLIC_ env credentials (works local; empty in cloud unless build-arg set)
      const defaultUsername = process.env.NEXT_PUBLIC_PAPERLESS_USER || '';
      const defaultPassword = process.env.NEXT_PUBLIC_PAPERLESS_PASSWORD || '';
      if (defaultUsername && defaultPassword) {
        try {
          await paperlessService.authenticate(defaultUsername, defaultPassword);
          setConnected(true);
          fetchData();
          return;
        } catch (err) {
          setConnectionDiagnostic({ step: 'Env credentials', message: err instanceof Error ? err.message : String(err) });
        }
      }

      // 3) Try session credentials from "Use for Open Paperless this session"
      if (typeof sessionStorage !== 'undefined') {
        const sessionUser = sessionStorage.getItem(PAPERLESS_UI_SESSION_USER);
        const sessionPass = sessionStorage.getItem(PAPERLESS_UI_SESSION_PASS);
        if (sessionUser && sessionPass) {
          try {
            await paperlessService.authenticate(sessionUser, sessionPass);
            setConnected(true);
            fetchData();
            return;
          } catch (err) {
            setConnectionDiagnostic({ step: 'Session credentials', message: err instanceof Error ? err.message : String(err) });
          }
        }
      }

      // 4) Ask the server for a token (PAPERLESS_ADMIN_USER/PASSWORD). Primary path in cloud.
      try {
        const res = await fetch('/api/paperless-ui/token', {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: '{}',
        });
        const data = await res.json().catch(() => ({}));
        if (res.ok && data.token) {
          paperlessService.setToken(data.token);
          if (typeof window !== 'undefined') {
            localStorage.setItem('paperless_token', data.token);
          }
          setConnected(true);
          fetchData();
          return;
        }
        setConnectionDiagnostic({
          step: 'Server token',
          status: res.status,
          message: data.error || data.details || data.hint || `HTTP ${res.status}`,
        });
      } catch (err) {
        setConnectionDiagnostic({
          step: 'Server token',
          message: err instanceof Error ? err.message : 'Network error',
        });
      }

      setLoading(false);
    };

    if (user && !authLoading) {
      init();
    }
  }, [user, authLoading, checkConnection, fetchData]);

  const filteredDocuments = documents.filter((doc) => {
    if (searchTerm) {
      const search = searchTerm.toLowerCase();
      if (
        !doc.title.toLowerCase().includes(search) &&
        !doc.original_file_name.toLowerCase().includes(search) &&
        !doc.content?.toLowerCase().includes(search)
      ) {
        return false;
      }
    }

    if (filterType !== 'all' && doc.document_type !== parseInt(filterType)) {
      return false;
    }

    if (filterStatus !== 'all' && doc.lifecycleState?.toLowerCase() !== filterStatus) {
      return false;
    }

    return true;
  });

  const stats = {
    total: documents.length,
    draft: documents.filter((d) => d.lifecycleState?.toLowerCase() === 'draft').length,
    submitted: documents.filter((d) => d.lifecycleState?.toLowerCase() === 'submitted').length,
    approved: documents.filter((d) => d.lifecycleState?.toLowerCase() === 'approved').length,
    rejected: documents.filter((d) => d.lifecycleState?.toLowerCase() === 'rejected').length,
  };

  if (authLoading) {
    return (
      <ProtectedRoute>
        <AppShell title="Documents">
          <div className="flex-1 flex items-center justify-center min-h-[50vh]">
            <div className="animate-spin rounded-full h-32 w-32 border-b-2 border-gray-900"></div>
          </div>
        </AppShell>
      </ProtectedRoute>
    );
  }

  return (
    <ProtectedRoute>
      <AppShell
        title="Document Management"
        subtitle="View and manage documents linked to orders, tasks, and vendors"
      >
        <div className="max-w-7xl mx-auto space-y-6 pb-8">
          {/* Connection Status / Config */}
          {!connected && (
            <Card className="border-yellow-200 bg-yellow-50">
              <CardContent className="py-4 space-y-2">
                <div className="flex items-center justify-between flex-wrap gap-2">
                  <div className="flex items-center gap-2">
                    <AlertCircle className="h-5 w-5 text-yellow-600 shrink-0" />
                    <span className="text-yellow-800">
                      Not connected to Paperless-ngx document management system
                    </span>
                  </div>
                  <Dialog open={configDialogOpen} onOpenChange={setConfigDialogOpen}>
                    <DialogTrigger asChild>
                      <Button size="sm">
                        <Settings className="w-4 h-4 mr-2" />
                        Connect
                      </Button>
                    </DialogTrigger>
                    <PaperlessConfigDialog
                      open={configDialogOpen}
                      onOpenChange={setConfigDialogOpen}
                      onConnect={handleConnect}
                    />
                  </Dialog>
                </div>
                <p className="text-sm text-yellow-700">
                  Cloud: set server env <code className="bg-yellow-100 px-1 rounded">PAPERLESS_ADMIN_USER</code> and <code className="bg-yellow-100 px-1 rounded">PAPERLESS_ADMIN_PASSWORD</code> on the wfmApp container for auto-connect, or click Connect and sign in.{' '}
                  <a href="/api/paperless-ui/token" target="_blank" rel="noopener noreferrer" className="underline font-medium">
                    Check server config
                  </a>
                </p>
                {connectionDiagnostic && (
                  <div className="mt-2 p-2 bg-amber-100 border border-amber-300 rounded text-sm font-mono">
                    <strong>Why list is empty:</strong> {connectionDiagnostic.step} — {connectionDiagnostic.status ? `HTTP ${connectionDiagnostic.status}. ` : ''}
                    {connectionDiagnostic.message}
                    {connectionDiagnostic.status === 400 && ' Set PAPERLESS_ADMIN_USER and PAPERLESS_ADMIN_PASSWORD on the wfmApp container.'}
                    {connectionDiagnostic.status === 502 && ' Set PAPERLESS_SERVICE_INTERNAL_URL and ensure Paperless is reachable from wfmApp.'}
                  </div>
                )}
              </CardContent>
            </Card>
          )}

          {connected && (
            <>
              {/* Stats Cards */}
              <div className="grid grid-cols-2 md:grid-cols-5 gap-4">
                <Card>
                  <CardContent className="pt-4">
                    <div className="flex items-center justify-between">
                      <div>
                        <p className="text-sm text-muted-foreground">Total Documents</p>
                        <p className="text-2xl font-bold">{stats.total}</p>
                      </div>
                      <FileText className="h-8 w-8 text-muted-foreground" />
                    </div>
                  </CardContent>
                </Card>
                <Card>
                  <CardContent className="pt-4">
                    <div className="flex items-center justify-between">
                      <div>
                        <p className="text-sm text-muted-foreground">Draft</p>
                        <p className="text-2xl font-bold">{stats.draft}</p>
                      </div>
                      <Clock className="h-8 w-8 text-gray-500" />
                    </div>
                  </CardContent>
                </Card>
                <Card>
                  <CardContent className="pt-4">
                    <div className="flex items-center justify-between">
                      <div>
                        <p className="text-sm text-muted-foreground">Pending Review</p>
                        <p className="text-2xl font-bold">{stats.submitted}</p>
                      </div>
                      <AlertCircle className="h-8 w-8 text-yellow-500" />
                    </div>
                  </CardContent>
                </Card>
                <Card>
                  <CardContent className="pt-4">
                    <div className="flex items-center justify-between">
                      <div>
                        <p className="text-sm text-muted-foreground">Approved</p>
                        <p className="text-2xl font-bold">{stats.approved}</p>
                      </div>
                      <CheckCircle2 className="h-8 w-8 text-green-500" />
                    </div>
                  </CardContent>
                </Card>
                <Card>
                  <CardContent className="pt-4">
                    <div className="flex items-center justify-between">
                      <div>
                        <p className="text-sm text-muted-foreground">Rejected</p>
                        <p className="text-2xl font-bold">{stats.rejected}</p>
                      </div>
                      <XCircle className="h-8 w-8 text-red-500" />
                    </div>
                  </CardContent>
                </Card>
              </div>

              {/* Search and Filters */}
              <Card>
                <CardContent className="py-4">
                  <div className="flex flex-col md:flex-row gap-4 items-end">
                    <div className="flex-1">
                      <Label className="text-sm text-muted-foreground">Search</Label>
                      <div className="relative">
                        <Search className="absolute left-3 top-1/2 transform -translate-y-1/2 text-gray-400 h-4 w-4" />
                        <Input
                          placeholder="Search documents..."
                          className="pl-10"
                          value={searchTerm}
                          onChange={(e) => setSearchTerm(e.target.value)}
                        />
                      </div>
                    </div>
                    <div className="w-full md:w-48">
                      <Label className="text-sm text-muted-foreground">Document Type</Label>
                      <Select value={filterType} onValueChange={setFilterType}>
                        <SelectTrigger>
                          <SelectValue placeholder="All Types" />
                        </SelectTrigger>
                        <SelectContent>
                          <SelectItem value="all">All Types</SelectItem>
                          {documentTypes.map((type) => (
                            <SelectItem key={type.id} value={type.id.toString()}>
                              {type.name}
                            </SelectItem>
                          ))}
                        </SelectContent>
                      </Select>
                    </div>
                    <div className="w-full md:w-48">
                      <Label className="text-sm text-muted-foreground">Status</Label>
                      <Select value={filterStatus} onValueChange={setFilterStatus}>
                        <SelectTrigger>
                          <SelectValue placeholder="All Status" />
                        </SelectTrigger>
                        <SelectContent>
                          <SelectItem value="all">All Status</SelectItem>
                          <SelectItem value="draft">Draft</SelectItem>
                          <SelectItem value="submitted">Submitted</SelectItem>
                          <SelectItem value="approved">Approved</SelectItem>
                          <SelectItem value="rejected">Rejected</SelectItem>
                        </SelectContent>
                      </Select>
                    </div>
                    <Button variant="outline" onClick={fetchData} disabled={loading}>
                      <RefreshCw className={`w-4 h-4 mr-2 ${loading ? 'animate-spin' : ''}`} />
                      Refresh
                    </Button>
                  </div>
                </CardContent>
              </Card>

              {/* Error Display */}
              {error && (
                <Card className="border-red-200 bg-red-50">
                  <CardContent className="py-4">
                    <div className="flex items-center gap-2 text-red-600">
                      <XCircle className="h-4 w-4" />
                      <span>{error}</span>
                      <Button variant="outline" size="sm" onClick={fetchData}>
                        Retry
                      </Button>
                    </div>
                  </CardContent>
                </Card>
              )}

              {/* Loading */}
              {loading && (
                <div className="flex justify-center py-12">
                  <RefreshCw className="h-8 w-8 animate-spin text-gray-400" />
                </div>
              )}

              {/* Documents Table */}
              {!loading && !error && (
                <Card>
                  <CardHeader>
                    <CardTitle>Documents ({filteredDocuments.length})</CardTitle>
                  </CardHeader>
                  <CardContent>
                    {filteredDocuments.length === 0 ? (
                      <div className="text-center py-12 text-muted-foreground">
                        <p>No documents found</p>
                      </div>
                    ) : (
                      <Table>
                        <TableHeader>
                          <TableRow>
                            <TableHead>Title</TableHead>
                            <TableHead>Type</TableHead>
                            <TableHead>Status</TableHead>
                            <TableHead>Tags</TableHead>
                            <TableHead>Added</TableHead>
                            <TableHead className="text-right">Actions</TableHead>
                          </TableRow>
                        </TableHeader>
                        <TableBody>
                          {filteredDocuments.map((doc) => (
                            <TableRow key={doc.id}>
                              <TableCell>
                                <div>
                                  <p className="font-medium">{doc.title}</p>
                                  <p className="text-sm text-muted-foreground">
                                    {doc.original_file_name}
                                  </p>
                                </div>
                              </TableCell>
                              <TableCell>
                                {doc.documentTypeName && (
                                  <Badge variant="outline">{doc.documentTypeName}</Badge>
                                )}
                              </TableCell>
                              <TableCell>
                                {doc.lifecycleState && (
                                  <Badge className={getLifecycleColor(doc.lifecycleState)}>
                                    {getLifecycleIcon(doc.lifecycleState)}
                                    <span className="ml-1">{doc.lifecycleState}</span>
                                  </Badge>
                                )}
                              </TableCell>
                              <TableCell>
                                <div className="flex flex-wrap gap-1">
                                  {doc.tagObjects
                                    ?.filter((t) => !t.name.startsWith('lifecycle-'))
                                    .slice(0, 3)
                                    .map((tag) => (
                                      <Badge
                                        key={tag.id}
                                        variant="secondary"
                                        style={{ backgroundColor: tag.color, color: tag.text_color }}
                                      >
                                        {tag.name}
                                      </Badge>
                                    ))}
                                  {(doc.tagObjects?.filter((t) => !t.name.startsWith('lifecycle-'))
                                    .length || 0) > 3 && (
                                    <Badge variant="secondary">
                                      +{doc.tagObjects!.filter((t) => !t.name.startsWith('lifecycle-')).length - 3}
                                    </Badge>
                                  )}
                                </div>
                              </TableCell>
                              <TableCell>
                                {new Date(doc.added).toLocaleDateString()}
                              </TableCell>
                              <TableCell className="text-right">
                                <div className="flex justify-end gap-2">
                                  <Button
                                    variant="ghost"
                                    size="sm"
                                    onClick={() => {
                                      setPreviewDocument(doc);
                                      setPreviewDialogOpen(true);
                                    }}
                                  >
                                    <Eye className="w-4 h-4" />
                                  </Button>
                                  <Button
                                    variant="ghost"
                                    size="sm"
                                    onClick={async () => {
                                      const url = await paperlessService.getDocumentDownloadUrl(doc.id);
                                      window.open(url, '_blank');
                                    }}
                                  >
                                    <Download className="w-4 h-4" />
                                  </Button>
                                </div>
                              </TableCell>
                            </TableRow>
                          ))}
                        </TableBody>
                      </Table>
                    )}
                  </CardContent>
                </Card>
              )}

              {/* Preview Dialog */}
              <Dialog open={previewDialogOpen} onOpenChange={setPreviewDialogOpen}>
                {previewDocument && (
                  <DocumentPreviewDialogContent
                    document={previewDocument}
                    onOpenChange={setPreviewDialogOpen}
                    onWorkflowAction={handleOpenWorkflowDialog}
                  />
                )}
              </Dialog>

              {/* Workflow Action Confirmation Dialog */}
              <Dialog open={workflowDialogOpen} onOpenChange={setWorkflowDialogOpen}>
                <DialogContent className="max-w-md">
                  <DialogHeader>
                    <DialogTitle>
                      {selectedWorkflowAction && getActionLabel(selectedWorkflowAction)}
                    </DialogTitle>
                    <DialogDescription>
                      {selectedWorkflowAction === 'rejected' 
                        ? 'Please provide a reason for rejection.'
                        : 'Add an optional comment for this action.'}
                    </DialogDescription>
                  </DialogHeader>
                  <div className="space-y-4">
                    <div className="space-y-2">
                      <Label htmlFor="workflowComment">
                        {selectedWorkflowAction === 'rejected' ? 'Reason (required)' : 'Comment (optional)'}
                      </Label>
                      <textarea
                        id="workflowComment"
                        className="w-full min-h-[100px] px-3 py-2 text-sm border rounded-md resize-none focus:outline-none focus:ring-2 focus:ring-blue-500"
                        placeholder={selectedWorkflowAction === 'rejected' 
                          ? 'Enter reason for rejection...'
                          : 'Enter a comment...'}
                        value={workflowComment}
                        onChange={(e) => setWorkflowComment(e.target.value)}
                      />
                    </div>
                    <div className="flex justify-end gap-2">
                      <Button 
                        variant="outline" 
                        onClick={() => setWorkflowDialogOpen(false)}
                        disabled={workflowLoading}
                      >
                        Cancel
                      </Button>
                      <Button
                        variant={selectedWorkflowAction === 'rejected' ? 'destructive' : 'default'}
                        onClick={handleConfirmWorkflowAction}
                        disabled={workflowLoading || (selectedWorkflowAction === 'rejected' && !workflowComment.trim())}
                      >
                        {workflowLoading ? 'Processing...' : 'Confirm'}
                      </Button>
                    </div>
                  </div>
                </DialogContent>
              </Dialog>
            </>
          )}
        </div>
      </AppShell>
    </ProtectedRoute>
  );
};

export default function Page() {
  const [mounted, setMounted] = useState(false);
  
  useEffect(() => {
    setMounted(true);
  }, []);
  
  if (!mounted) {
    return (
      <div className="flex items-center justify-center min-h-screen">
        <div className="animate-spin rounded-full h-8 w-8 border-b-2 border-blue-600"></div>
      </div>
    );
  }
  
  return <DocumentsPage />;
}
