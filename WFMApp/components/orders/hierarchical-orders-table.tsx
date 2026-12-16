import React, { useState } from 'react';
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card';
import { Button } from '@/components/ui/button';
import { Badge } from '@/components/ui/badge';
import { Progress } from '@/components/ui/progress';
import { ChevronDown, ChevronRight, User, Calendar, RefreshCw, AlertCircle, Eye } from 'lucide-react';
import { cn } from '@/lib/utils';
import TaskDetailsModal from '@/components/task-details-modal';
import { Order, TaskInstance } from '@/lib/order-service';

interface HierarchicalOrdersTableProps {
  orders: Order[];
  loading: boolean;
  loadingOrderDetailsIds?: Set<string>;
  onRefreshOrder: (orderId: string) => void;
  onOrderExpand?: (orderId: string) => void;
}

function formatProcessTitle(p: { process_definition_key?: string; process_id?: string }) {
  const raw = p.process_definition_key || p.process_id || '';
  if (!raw) return 'Process';
  return raw
    .replace(/_/g, ' ')
    .replace(/\w\S*/g, (w) => w.charAt(0).toUpperCase() + w.slice(1).toLowerCase());
}

const HierarchicalOrdersTable: React.FC<HierarchicalOrdersTableProps> = ({
  orders,
  loading,
  loadingOrderDetailsIds = new Set(),
  onRefreshOrder,
  onOrderExpand,
}) => {
  const [expandedOrders, setExpandedOrders] = useState<Set<string>>(new Set());
  const [expandedProcesses, setExpandedProcesses] = useState<Set<string>>(new Set());
  const [selectedTask, setSelectedTask] = useState<TaskInstance | null>(null);
  const [isTaskModalOpen, setIsTaskModalOpen] = useState(false);

  const toggleOrderExpansion = (orderId: string) => {
    const newExpanded = new Set(expandedOrders);
    if (newExpanded.has(orderId)) {
      newExpanded.delete(orderId);
      const orderProcesses =
        orders.find((o) => String(o.id) === String(orderId))?.process_instances || [];
      setExpandedProcesses((prev) => {
        const next = new Set(prev);
        orderProcesses.forEach((p) => next.delete(p.id));
        return next;
      });
    } else {
      newExpanded.add(orderId);
      if (onOrderExpand) {
        onOrderExpand(orderId);
      }
    }
    setExpandedOrders(newExpanded);
  };

  const toggleProcessExpansion = (processId: string) => {
    setExpandedProcesses((prev) => {
      const next = new Set(prev);
      if (next.has(processId)) next.delete(processId);
      else next.add(processId);
      return next;
    });
  };

  const handleTaskDetailsClick = (task: TaskInstance) => {
    setSelectedTask(task);
    setIsTaskModalOpen(true);
  };

  const handleCloseTaskModal = () => {
    setIsTaskModalOpen(false);
    setSelectedTask(null);
  };

  const getStatusBadgeVariant = (status: string) => {
    switch (status) {
      case 'completed':
        return 'default';
      case 'in_progress':
        return 'secondary';
      case 'pending':
        return 'outline';
      case 'failed':
        return 'destructive';
      default:
        return 'outline';
    }
  };

  const formatStatusLabel = (status?: string) => {
    if (!status) return '';
    const withSpaces = status.replace(/_/g, ' ');
    return withSpaces.charAt(0).toUpperCase() + withSpaces.slice(1);
  };

  const getPriorityColor = (priority: string) => {
    switch (priority) {
      case 'urgent':
        return 'text-red-600';
      case 'high':
        return 'text-orange-600';
      case 'medium':
        return 'text-yellow-600';
      case 'low':
        return 'text-green-600';
      default:
        return 'text-gray-600';
    }
  };

  if (loading && orders.length === 0) {
    return (
      <Card>
        <CardContent className="flex justify-center p-8">
          <RefreshCw className="h-8 w-8 animate-spin" />
        </CardContent>
      </Card>
    );
  }

  return (
    <Card>
      <CardHeader>
        <CardTitle>Orders ({orders.length}) — List view</CardTitle>
      </CardHeader>
      <CardContent>
        <div className="space-y-2">
          {orders.map((order) => {
            const isOrderExpanded = expandedOrders.has(order.id);
            const orderProgress = order.total_tasks > 0 ? (order.completed_tasks / order.total_tasks) * 100 : 0;
            const processes = order.process_instances || [];
            const isLoadingNestedDetails = loading || loadingOrderDetailsIds.has(order.id);

            return (
              <div key={order.id} className="border rounded-lg overflow-hidden">
                <div
                  className="flex items-center p-4 hover:bg-gray-50 cursor-pointer border-b"
                  onClick={() => toggleOrderExpansion(order.id)}
                >
                  <div className="flex items-center space-x-3 flex-1">
                    <Button variant="ghost" size="sm" className="p-0 h-6 w-6">
                      {isOrderExpanded ? <ChevronDown className="h-4 w-4" /> : <ChevronRight className="h-4 w-4" />}
                    </Button>

                    <div className="flex items-center space-x-4 flex-1">
                      <div className="min-w-0 flex-1">
                        <div className="flex items-center space-x-2">
                          <span className="font-semibold text-lg">{order.external_id}</span>
                          <Badge variant={getStatusBadgeVariant(order.status)}>
                            {formatStatusLabel(order.status)}
                          </Badge>
                          <span className={cn('text-sm font-medium', getPriorityColor(order.priority || 'medium'))}>
                            {(order.priority || 'medium').toUpperCase()}
                          </span>
                        </div>
                        <p className="text-sm text-gray-600 truncate">{order.description}</p>
                        <div className="flex items-center space-x-4 text-xs text-gray-500 mt-1">
                          <span>Source: {order.source}</span>
                          <span>Customer: {order.customer_id}</span>
                          <span>Created: {new Date(order.created_at).toLocaleDateString()}</span>
                        </div>
                      </div>

                      <div className="flex items-center space-x-4">
                        <div className="text-right">
                          <div className="text-sm font-medium">
                            {order.completed_tasks}/{order.total_tasks} tasks
                          </div>
                          <div className="text-xs text-gray-500">{processes.length} processes</div>
                        </div>

                        <div className="w-32">
                          <Progress value={orderProgress} className="h-2" />
                          <div className="text-xs text-center mt-1 text-gray-600">{Math.round(orderProgress)}%</div>
                        </div>

                        <Button
                          variant="outline"
                          size="sm"
                          onClick={(e) => {
                            e.stopPropagation();
                            onRefreshOrder(order.id);
                          }}
                        >
                          <RefreshCw className="h-4 w-4" />
                        </Button>
                      </div>
                    </div>
                  </div>
                </div>

                {isOrderExpanded && (
                  <div className="bg-gray-50">
                    {processes.length === 0 ? (
                      <div className="flex justify-center items-center gap-2 p-4 text-sm text-gray-500">
                        {isLoadingNestedDetails ? (
                          <>
                            <RefreshCw className="h-4 w-4 animate-spin" />
                            Loading details...
                          </>
                        ) : (
                          'No processes found'
                        )}
                      </div>
                    ) : (
                      processes.map((process) => {
                        const isProcessExpanded = expandedProcesses.has(process.id);
                        const tasks = process.tasks || [];
                        const completedTasks = tasks.filter((t) => t.status === 'completed').length;
                        const totalProcessTasks = tasks.length;
                        const processProgress =
                          totalProcessTasks > 0 ? (completedTasks / totalProcessTasks) * 100 : 0;

                        return (
                          <div key={process.id} className="border-t">
                            <div
                              className="flex items-center p-4 pl-12 hover:bg-gray-100 cursor-pointer"
                              onClick={() => toggleProcessExpansion(process.id)}
                            >
                              <div className="flex items-center space-x-3 flex-1">
                                <Button variant="ghost" size="sm" className="p-0 h-5 w-5">
                                  {isProcessExpanded ? (
                                    <ChevronDown className="h-3 w-3" />
                                  ) : (
                                    <ChevronRight className="h-3 w-3" />
                                  )}
                                </Button>

                                <div className="flex items-center space-x-4 flex-1">
                                  <div className="min-w-0 flex-1">
                                    <div className="flex items-center space-x-2">
                                      <span className="font-medium">
                                        {formatProcessTitle({
                                          process_definition_key: process.process_definition_key,
                                          process_id: (process as { process_id?: string }).process_id,
                                        })}
                                      </span>
                                      <Badge variant={getStatusBadgeVariant(process.status)} className="text-xs">
                                        {formatStatusLabel(process.status)}
                                      </Badge>
                                    </div>
                                    {process.created_at && (
                                      <div className="text-xs text-gray-500 mt-1">
                                        Created: {new Date(process.created_at).toLocaleString()}
                                      </div>
                                    )}
                                  </div>

                                  <div className="flex items-center space-x-4">
                                    <div className="text-right text-sm">
                                      <div>
                                        {completedTasks}/{totalProcessTasks} tasks
                                      </div>
                                    </div>

                                    <div className="w-24">
                                      <Progress value={processProgress} className="h-1.5" />
                                      <div className="text-xs text-center mt-1 text-gray-600">
                                        {Math.round(processProgress)}%
                                      </div>
                                    </div>
                                  </div>
                                </div>
                              </div>
                            </div>

                            {isProcessExpanded && (
                              <div className="bg-white">
                                {tasks.map((task) => (
                                  <div
                                    key={task.id}
                                    className="flex items-center p-3 pl-20 border-t border-gray-100 hover:bg-gray-50"
                                  >
                                    <div className="flex items-center space-x-4 flex-1">
                                      <div className="min-w-0 flex-1">
                                        <div className="flex items-center space-x-2">
                                          <span className="text-sm font-medium">{task.name || 'Task'}</span>
                                          <Badge variant={getStatusBadgeVariant(task.status)} className="text-xs">
                                            {task.status === 'assigned'
                                              ? 'Assigned'
                                              : task.status === 'in_progress'
                                                ? 'In progress'
                                                : task.status.replace('_', ' ')}
                                          </Badge>
                                        </div>
                                        {task.created_at && (
                                          <div className="text-xs text-gray-500 mt-1">
                                            Created: {new Date(task.created_at).toLocaleDateString()}
                                          </div>
                                        )}
                                      </div>

                                      <div className="flex items-center space-x-4 text-sm">
                                        <div className="flex items-center space-x-1">
                                          <User className="h-3 w-3" />
                                          <span>
                                            {task.assigned_technician_name ||
                                              task.technician_name ||
                                              (task.assigned_technician_id ? 'Assigned' : 'Unassigned')}
                                          </span>
                                        </div>

                                        {task.scheduled_start && (
                                          <div className="flex items-center space-x-1">
                                            <Calendar className="h-3 w-3" />
                                            <span>{new Date(task.scheduled_start).toLocaleDateString()}</span>
                                          </div>
                                        )}

                                        {task.status === 'pending' && !task.assigned_technician_id && (
                                          <AlertCircle className="h-4 w-4 text-orange-500" />
                                        )}

                                        <Button
                                          variant="ghost"
                                          size="sm"
                                          onClick={(e) => {
                                            e.stopPropagation();
                                            handleTaskDetailsClick(task);
                                          }}
                                          className="h-8 w-8 p-0"
                                        >
                                          <Eye className="h-4 w-4" />
                                        </Button>
                                      </div>
                                    </div>
                                  </div>
                                ))}
                                {tasks.length === 0 && (
                                  <div className="p-3 pl-20 text-xs text-gray-400 border-t">No tasks in this process</div>
                                )}
                              </div>
                            )}
                          </div>
                        );
                      })
                    )}
                  </div>
                )}
              </div>
            );
          })}
        </div>
      </CardContent>

      {selectedTask && (
        <TaskDetailsModal task={selectedTask} isOpen={isTaskModalOpen} onClose={handleCloseTaskModal} />
      )}
    </Card>
  );
};

export default HierarchicalOrdersTable;
