"use client";

import React, { useState, useEffect } from 'react';
import { Card, CardContent } from '@/components/ui/card';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select';
import { Search, Filter, List, Table, RefreshCw } from 'lucide-react';
import { ProtectedRoute } from '../../components/protected-route';
import AppShell from '@/components/app-shell';
import NestedTableView from '@/components/orders/nested-table-view';
import HierarchicalOrdersTable from '@/components/orders/hierarchical-orders-table';
import { orderService, Order } from '@/lib/order-service';
import { useAuth } from '@/contexts/auth-context';

const OrdersPage = () => {
  const { user, isLoading: authLoading } = useAuth();
  const [orders, setOrders] = useState<Order[]>([]);
  const [loading, setLoading] = useState(true);
  /** Per-order fetch for nested processes (page `loading` is only for the list). */
  const [orderDetailsLoadingIds, setOrderDetailsLoadingIds] = useState<Set<string>>(new Set());
  const [searchTerm, setSearchTerm] = useState('');
  const [statusFilter, setStatusFilter] = useState('all');
  const [priorityFilter, setPriorityFilter] = useState('all');
  const [viewMode, setViewMode] = useState<'hierarchical' | 'table'>('table');
  const [page, setPage] = useState(1);

  useEffect(() => {
    if (user && !authLoading) {
      fetchOrders();
    }
  }, [user, authLoading, page, statusFilter]);

  const fetchOrders = async () => {
    try {
      setLoading(true);
      const data = await orderService.getOrders({
        skip: (page - 1) * 10,
        limit: 10,
        status: statusFilter === 'all' ? undefined : statusFilter,
        search: searchTerm || undefined
      });
      setOrders(data);
    } catch (error) {
      console.error('Failed to fetch orders:', error);
    } finally {
      setLoading(false);
    }
  };

  const handleSearch = () => {
    setPage(1);
    fetchOrders();
  };

  const setOrderDetailsLoading = (orderId: string, busy: boolean) => {
    setOrderDetailsLoadingIds((prev) => {
      const next = new Set(prev);
      if (busy) next.add(orderId);
      else next.delete(orderId);
      return next;
    });
  };

  const handleRefreshOrder = async (orderId: string) => {
    setOrderDetailsLoading(orderId, true);
    try {
      const updatedOrder = await orderService.getOrderDetails(orderId);
      setOrders((prev) =>
        prev.map((o) =>
          String(o.id) === String(orderId) ? { ...o, ...updatedOrder } : o,
        ),
      );
    } catch (error) {
      console.error('Failed to refresh order:', error);
    } finally {
      setOrderDetailsLoading(orderId, false);
    }
  };

  // Always refresh live process/task rows on expand — list endpoint serves a denormalized
  // snapshot that can lag behind task_instances after mobile/API completes.
  const handleOrderExpand = async (orderId: string) => {
    await handleRefreshOrder(orderId);
  };

  const filteredOrders = orders.filter(order => {
    const orderPriority = order.priority || 'medium';
    const matchesPriority = priorityFilter === 'all' || orderPriority === priorityFilter;

    return matchesPriority;
  });

  // Calculate summary statistics
  const totalOrders = filteredOrders.length;
  // These counts might be inaccurate if details aren't loaded, but that's expected for summary of list
  const totalTasks = filteredOrders.reduce((sum, order) => sum + (order.total_tasks || 0), 0);
  const completedTasks = filteredOrders.reduce((sum, order) => sum + (order.completed_tasks || 0), 0);
  const pendingTasks = totalTasks - completedTasks;

  if (authLoading) {
    return <div>Loading...</div>;
  }

  return (
    <ProtectedRoute>
      <AppShell title="Orders" subtitle="Manage and track order processing">
        <div className="space-y-6">
          <div className="flex justify-between items-center">
            <div>
              <h1 className="text-3xl font-bold">Orders</h1>
              <p className="text-muted-foreground">Manage and track order processing</p>
            </div>
            <div className="flex gap-2">
              <Button variant="outline" onClick={fetchOrders} disabled={loading}>
                <RefreshCw className={`mr-2 h-4 w-4 ${loading ? 'animate-spin' : ''}`} />
                Refresh
              </Button>
            </div>
          </div>

          {/* Summary Stats */}
          <Card className="animate-fade-in hover:shadow-lg transition-all duration-300 hover:scale-[1.02]">
            <CardContent className="py-4">
              <div className="flex items-center justify-between w-full">
                <div className="flex items-center space-x-2">
                  <span className="text-sm font-medium text-muted-foreground">Total Orders:</span>
                  <span className="text-lg font-bold">{totalOrders}</span>
                </div>
                <div className="flex items-center space-x-2">
                  <span className="text-sm font-medium text-muted-foreground">Total Tasks:</span>
                  <span className="text-lg font-bold">{totalTasks}</span>
                </div>
                <div className="flex items-center space-x-2">
                  <span className="text-sm font-medium text-muted-foreground">Completed Tasks:</span>
                  <span className="text-lg font-bold text-green-600">{completedTasks}</span>
                </div>
                <div className="flex items-center space-x-2">
                  <span className="text-sm font-medium text-muted-foreground">Pending Tasks:</span>
                  <span className="text-lg font-bold text-orange-600">{pendingTasks}</span>
                </div>
              </div>
            </CardContent>
          </Card>

          {/* Filters & View Options */}
          <Card className="animate-slide-up hover:shadow-md transition-all duration-300">
            <CardContent className="py-4">
              <div className="flex gap-4 items-center flex-wrap">
                <Filter className="h-5 w-5 text-muted-foreground" />

                {/* Search Bar */}
                <div className="relative flex-1 min-w-[200px] flex items-center gap-2">
                  <div className="relative flex-1">
                    <Search className="absolute left-3 top-1/2 transform -translate-y-1/2 text-gray-400 h-4 w-4" />
                    <Input
                      type="text"
                      placeholder="Search orders..."
                      value={searchTerm}
                      onChange={(e) => setSearchTerm(e.target.value)}
                      onKeyDown={(e) => e.key === 'Enter' && handleSearch()}
                      className="pl-10"
                    />
                  </div>
                  <Button variant="secondary" onClick={handleSearch}>Search</Button>
                </div>

                <Select value={statusFilter} onValueChange={(val) => { setStatusFilter(val); setPage(1); }}>
                  <SelectTrigger className="w-40">
                    <SelectValue placeholder="All Statuses" />
                  </SelectTrigger>
                  <SelectContent>
                    <SelectItem value="all">All Statuses</SelectItem>
                    <SelectItem value="pending">Pending</SelectItem>
                    <SelectItem value="in_progress">In Progress</SelectItem>
                    <SelectItem value="completed">Completed</SelectItem>
                    <SelectItem value="cancelled">Cancelled</SelectItem>
                  </SelectContent>
                </Select>
                <Select value={priorityFilter} onValueChange={setPriorityFilter}>
                  <SelectTrigger className="w-40">
                    <SelectValue placeholder="All Priorities" />
                  </SelectTrigger>
                  <SelectContent>
                    <SelectItem value="all">All Priorities</SelectItem>
                    <SelectItem value="high">High</SelectItem>
                    <SelectItem value="medium">Medium</SelectItem>
                    <SelectItem value="low">Low</SelectItem>
                  </SelectContent>
                </Select>

                {/* View Toggle Buttons */}
                <div className="flex">
                  <Button
                    variant={viewMode === 'hierarchical' ? 'default' : 'outline'}
                    size="sm"
                    onClick={() => setViewMode('hierarchical')}
                    className="rounded-r-none"
                  >
                    <List className="mr-2 h-4 w-4" />
                    List
                  </Button>
                  <Button
                    variant={viewMode === 'table' ? 'default' : 'outline'}
                    size="sm"
                    onClick={() => setViewMode('table')}
                    className="rounded-l-none"
                  >
                    <Table className="mr-2 h-4 w-4" />
                    Table
                  </Button>
                </div>
              </div>
            </CardContent>
          </Card>

          {/* Orders Display */}
          {viewMode === 'table' ? (
            <NestedTableView
              orders={filteredOrders}
              loading={loading}
              loadingOrderDetailsIds={orderDetailsLoadingIds}
              onRefreshOrder={handleRefreshOrder}
              onOrderExpand={handleOrderExpand}
            />
          ) : (
            <HierarchicalOrdersTable
              orders={filteredOrders}
              loading={loading}
              loadingOrderDetailsIds={orderDetailsLoadingIds}
              onRefreshOrder={handleRefreshOrder}
              onOrderExpand={handleOrderExpand}
            />
          )}

          <div className="flex items-center justify-between">
            <Button
              variant="outline"
              disabled={page === 1 || loading}
              onClick={() => setPage(p => p - 1)}
            >
              Previous
            </Button>
            <span className="text-sm text-muted-foreground">Page {page}</span>
            <Button
              variant="outline"
              disabled={orders.length < 10 || loading}
              onClick={() => setPage(p => p + 1)}
            >
              Next
            </Button>
          </div>
        </div>
      </AppShell>
    </ProtectedRoute>
  );
};

export default OrdersPage;
