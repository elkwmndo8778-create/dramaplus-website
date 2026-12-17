declare module '@firebase/rules-unit-testing' {
  import type { Firestore } from 'firebase/firestore';

  export interface RulesTestContext {
    firestore(): Firestore;
  }

  export interface RulesTestEnvironment {
    clearFirestore(): Promise<void>;
    cleanup(): Promise<void>;
    authenticatedContext(uid: string, tokenOptions?: Record<string, unknown>): RulesTestContext;
    unauthenticatedContext(): RulesTestContext;
    withSecurityRulesDisabled(
      callback: (context: RulesTestContext) => Promise<void>,
    ): Promise<void>;
  }

  export function initializeTestEnvironment(options: {
    projectId: string;
    firestore: { rules: string; host?: string; port?: number };
  }): Promise<RulesTestEnvironment>;

  export function assertSucceeds<T>(promise: Promise<T>): Promise<T>;
  export function assertFails<T>(promise: Promise<T>): Promise<void>;
}
