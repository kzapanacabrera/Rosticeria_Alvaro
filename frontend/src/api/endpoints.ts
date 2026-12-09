export const API_ENDPOINTS = {
  ORDERS: {
    BASE: '/api/v1/orders',
    BY_ID: (id: string) => `/api/v1/orders/${id}`,
    BY_NUMBER: (num: string) => `/api/v1/orders/number/${num}`,
    PAY: (id: string) => `/api/v1/orders/${id}/pay`,
    UPDATE_STATUS: (id: string) => `/api/v1/orders/${id}/status`,
  },
  HARDWARE: {
    DRAWER_OPEN: '/api/v1/hardware/printer/drawer/open',
    TEST_RECEIPT: '/api/v1/hardware/printer/test-receipt',
    STATUS: '/api/v1/hardware/printer/status',
  },
  ANALYTICS: {
    RECENT_EVENTS: '/api/v1/analytics/events/recent',
    ORDER_EVENTS: (orderId: string) => `/api/v1/analytics/events/order/${orderId}`,
    RANGE: '/api/v1/analytics/events/range',
  },
  WS: {
    ENDPOINT: '/ws',
    TOPIC_ORDERS: '/topic/orders',
    TOPIC_ORDERS_PAID: '/topic/orders/paid',
    TOPIC_ORDERS_STATUS: '/topic/orders/status',
  },
} as const;
