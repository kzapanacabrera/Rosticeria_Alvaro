import { Client, IMessage } from '@stomp/stompjs';
import SockJS from 'sockjs-client';
import { API_ENDPOINTS } from './endpoints';

export type MessageCallback<T> = (data: T) => void;

class SpiedoWebSocketManager {
  private client: Client | null = null;
  private isConnected = false;

  public connect(onConnected?: () => void, onError?: (err: unknown) => void): void {
    if (this.client && this.isConnected) {
      if (onConnected) onConnected();
      return;
    }

    this.client = new Client({
      webSocketFactory: () => new SockJS(API_ENDPOINTS.WS.ENDPOINT),
      reconnectDelay: 5000,
      heartbeatIncoming: 10000,
      heartbeatOutgoing: 10000,
      onConnect: () => {
        this.isConnected = true;
        console.log('[SpiedoPOS WebSocket] Connected to real-time broker');
        if (onConnected) onConnected();
      },
      onDisconnect: () => {
        this.isConnected = false;
        console.log('[SpiedoPOS WebSocket] Disconnected');
      },
      onStompError: (frame) => {
        console.error('[SpiedoPOS WebSocket] STOMP Error: ', frame.headers['message']);
        if (onError) onError(frame);
      },
    });

    this.client.activate();
  }

  public subscribe<T>(topic: string, callback: MessageCallback<T>): () => void {
    if (!this.client) {
      throw new Error('WebSocket client not initialized. Call connect() first.');
    }

    const subscription = this.client.subscribe(topic, (message: IMessage) => {
      try {
        const parsed: T = JSON.parse(message.body);
        callback(parsed);
      } catch (err) {
        console.error('[SpiedoPOS WebSocket] Error parsing payload from topic:', topic, err);
      }
    });

    return () => {
      subscription.unsubscribe();
    };
  }

  public disconnect(): void {
    if (this.client) {
      this.client.deactivate();
      this.isConnected = false;
    }
  }

  public getConnectionStatus(): boolean {
    return this.isConnected;
  }
}

export const wsManager = new SpiedoWebSocketManager();
