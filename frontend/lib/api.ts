import {
  LoginData,
  SignupData,
  AuthResponse,
  LoginResponse,
  MfaRequiredResponse,
  TwoFactorSetupResponse,
  RecoveryCodesResponse,
  UserResponse,
  TenantResponse,
  TenantRequest,
  SessionResponse,
  CurrentSessionResponse,
  RefreshTokenResponse,
  SwitchTenantRequest,
  MembershipResponse,
  UpdateMemberRequest,
  InvitationRequest,
  InvitationResponse,
  CreateInviteResponse,
  AcceptInviteRequest,
  EntitlementResponse,
  PlanDefinition,
  CheckoutRequest,
  CheckoutResponse,
  SubscriptionResponse,
  Invoice,
  ApplicationSettingResponse,
  ApplicationSettingRequest,
  StripePlanResponse,
  StripeConsistencyReport,
  StripeMode,
  PlanPriceStatusResponse,
  PlanActivationRequest,
} from './types';

// Re-export types for convenience
export type {
  LoginData,
  SignupData,
  AuthResponse,
  UserResponse,
  TenantResponse,
  TenantRequest,
  SessionResponse,
  CurrentSessionResponse,
  RefreshTokenResponse,
  SwitchTenantRequest,
  MembershipResponse,
  UpdateMemberRequest,
  InvitationRequest,
  InvitationResponse,
  CreateInviteResponse,
  AcceptInviteRequest,
  EntitlementResponse,
  PlanDefinition,
  CheckoutRequest,
  CheckoutResponse,
  SubscriptionResponse,
  Invoice,
  ApplicationSettingResponse,
  ApplicationSettingRequest,
  MfaRequiredResponse,
  TwoFactorSetupResponse,
  RecoveryCodesResponse,
};

const API_BASE_URL = process.env.NEXT_PUBLIC_API_URL || 'http://localhost:8080/api';

export class ApiError extends Error {
  constructor(public status: number, message: string, public data?: unknown, public retryAfterSeconds?: number) {
    super(message);
    this.name = 'ApiError';
  }
}

export class ApiClient {
  private static getAuthHeader(): HeadersInit {
    if (typeof window === 'undefined') {
      return {
        'Content-Type': 'application/json',
      };
    }
    const token = localStorage.getItem('token');
    if (token) {
      return {
        'Authorization': `Bearer ${token}`,
        'Content-Type': 'application/json',
      };
    }
    return {
      'Content-Type': 'application/json',
    };
  }

  private static handleUnauthorized(): void {
    if (typeof window === 'undefined') {
      return;
    }

    // Token und Cookie entfernen
    localStorage.removeItem('token');
    document.cookie = 'token=; path=/; expires=Thu, 01 Jan 1970 00:00:01 GMT';

    // Event auslösen, damit Auth-Context reagieren kann
    window.dispatchEvent(new CustomEvent('unauthorized'));

    // Zur Login-Seite weiterleiten
    window.location.href = '/auth/login';
  }

  private static async handleResponse<T>(response: Response): Promise<T> {
    if (!response.ok) {
      let errorMessage = `Request failed with status ${response.status}`;
      let errorData;
      
      try {
        const text = await response.text();
        try {
          errorData = JSON.parse(text);
          errorMessage = errorData.message || errorData.error || errorMessage;
        } catch {
          // If response is not JSON, use the text or status text
          errorMessage = text || response.statusText || errorMessage;
        }
      } catch {
        errorMessage = response.statusText || errorMessage;
      }
      
      // Bei 403 Forbidden: Benutzer ausloggen und zur Login-Seite weiterleiten
      if (response.status === 403) {
        this.handleUnauthorized();
      }

      let retryAfterSeconds: number | undefined;
      if (response.status === 429) {
        const parsed = parseInt(response.headers.get('Retry-After') ?? '', 10);
        if (!Number.isNaN(parsed) && parsed >= 0) {
          retryAfterSeconds = parsed;
        }
      }

      throw new ApiError(response.status, errorMessage, errorData, retryAfterSeconds);
    }
    
    // Handle 204 No Content
    if (response.status === 204) {
      return {} as T;
    }
    
    // Try to parse JSON response
    try {
      const text = await response.text();
      if (!text || text.trim() === '') {
        return {} as T;
      }
      return JSON.parse(text);
    } catch (error) {
      console.error('Failed to parse JSON response:', error);
      throw new ApiError(500, 'Invalid JSON response from server', error);
    }
  }

  // ========== Auth APIs ==========
  static async login(data: LoginData): Promise<LoginResponse> {
    const response = await fetch(`${API_BASE_URL}/auth/login`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
      },
      body: JSON.stringify(data),
    });
    return this.handleResponse<LoginResponse>(response);
  }

  static async loginWithMfa(mfaToken: string, code: string): Promise<AuthResponse> {
    const response = await fetch(`${API_BASE_URL}/auth/login/2fa`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ mfaToken, code }),
    });
    return this.handleResponse<AuthResponse>(response);
  }

  static async setupTwoFactor(): Promise<TwoFactorSetupResponse> {
    const response = await fetch(`${API_BASE_URL}/auth/2fa/setup`, {
      method: 'POST',
      headers: this.getAuthHeader(),
    });
    return this.handleResponse<TwoFactorSetupResponse>(response);
  }

  static async enableTwoFactor(code: string): Promise<RecoveryCodesResponse> {
    const response = await fetch(`${API_BASE_URL}/auth/2fa/enable`, {
      method: 'POST',
      headers: this.getAuthHeader(),
      body: JSON.stringify({ code }),
    });
    return this.handleResponse<RecoveryCodesResponse>(response);
  }

  static async disableTwoFactor(password: string, code: string): Promise<void> {
    const response = await fetch(`${API_BASE_URL}/auth/2fa/disable`, {
      method: 'POST',
      headers: this.getAuthHeader(),
      body: JSON.stringify({ password, code }),
    });
    await this.handleResponse<unknown>(response);
  }

  static async regenerateRecoveryCodes(code: string): Promise<RecoveryCodesResponse> {
    const response = await fetch(`${API_BASE_URL}/auth/2fa/recovery-codes`, {
      method: 'POST',
      headers: this.getAuthHeader(),
      body: JSON.stringify({ code }),
    });
    return this.handleResponse<RecoveryCodesResponse>(response);
  }

  static async signup(data: SignupData): Promise<AuthResponse> {
    const response = await fetch(`${API_BASE_URL}/auth/signup`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
      },
      body: JSON.stringify(data),
    });
    return this.handleResponse<AuthResponse>(response);
  }

  static async getCurrentUser(): Promise<UserResponse> {
    const response = await fetch(`${API_BASE_URL}/users/me`, {
      method: 'GET',
      headers: this.getAuthHeader(),
    });
    return this.handleResponse<UserResponse>(response);
  }

  // ========== Tenant APIs ==========
  static async createTenant(data: TenantRequest): Promise<TenantResponse> {
    const response = await fetch(`${API_BASE_URL}/tenants`, {
      method: 'POST',
      headers: this.getAuthHeader(),
      body: JSON.stringify(data),
    });
    return this.handleResponse<TenantResponse>(response);
  }

  static async getTenant(tenantId: string): Promise<TenantResponse> {
    const response = await fetch(`${API_BASE_URL}/tenants/${tenantId}`, {
      method: 'GET',
      headers: this.getAuthHeader(),
    });
    return this.handleResponse<TenantResponse>(response);
  }

  static async getUserTenants(): Promise<TenantResponse[]> {
    const response = await fetch(`${API_BASE_URL}/me/tenants`, {
      method: 'GET',
      headers: this.getAuthHeader(),
    });
    return this.handleResponse<TenantResponse[]>(response);
  }

  // ========== Session APIs ==========
  static async switchTenant(data: SwitchTenantRequest): Promise<SessionResponse> {
    const response = await fetch(`${API_BASE_URL}/sessions/switch-tenant`, {
      method: 'POST',
      headers: this.getAuthHeader(),
      body: JSON.stringify(data),
    });
    return this.handleResponse<SessionResponse>(response);
  }

  static async refreshSession(): Promise<RefreshTokenResponse> {
    const response = await fetch(`${API_BASE_URL}/sessions/refresh`, {
      method: 'POST',
      headers: this.getAuthHeader(),
    });
    return this.handleResponse<RefreshTokenResponse>(response);
  }

  static async getCurrentSession(): Promise<CurrentSessionResponse> {
    const response = await fetch(`${API_BASE_URL}/sessions/current`, {
      method: 'GET',
      headers: this.getAuthHeader(),
    });
    return this.handleResponse<CurrentSessionResponse>(response);
  }

  // ========== Member APIs ==========
  static async getTenantMembers(tenantId: string): Promise<MembershipResponse[]> {
    const response = await fetch(`${API_BASE_URL}/tenants/${tenantId}/members`, {
      method: 'GET',
      headers: this.getAuthHeader(),
    });
    return this.handleResponse<MembershipResponse[]>(response);
  }

  static async updateMember(
    tenantId: string,
    userId: string,
    data: UpdateMemberRequest
  ): Promise<MembershipResponse> {
    const response = await fetch(`${API_BASE_URL}/tenants/${tenantId}/members/${userId}`, {
      method: 'PATCH',
      headers: this.getAuthHeader(),
      body: JSON.stringify(data),
    });
    return this.handleResponse<MembershipResponse>(response);
  }

  // ========== Invite APIs ==========
  static async createInvite(tenantId: string, data: InvitationRequest): Promise<CreateInviteResponse> {
    const response = await fetch(`${API_BASE_URL}/tenants/${tenantId}/invites`, {
      method: 'POST',
      headers: this.getAuthHeader(),
      body: JSON.stringify(data),
    });
    return this.handleResponse<CreateInviteResponse>(response);
  }

  static async getPendingInvites(tenantId: string): Promise<InvitationResponse[]> {
    const response = await fetch(`${API_BASE_URL}/tenants/${tenantId}/invites`, {
      method: 'GET',
      headers: this.getAuthHeader(),
    });
    return this.handleResponse<InvitationResponse[]>(response);
  }

  static async acceptInvite(data: AcceptInviteRequest): Promise<void> {
    const response = await fetch(`${API_BASE_URL}/invites/accept`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
      },
      body: JSON.stringify(data),
    });
    return this.handleResponse<void>(response);
  }

  // ========== Entitlement APIs ==========
  static async getTenantEntitlements(tenantId: string): Promise<EntitlementResponse> {
    const response = await fetch(`${API_BASE_URL}/tenants/${tenantId}/entitlements`, {
      method: 'GET',
      headers: this.getAuthHeader(),
    });
    return this.handleResponse<EntitlementResponse>(response);
  }

  static async getMyEntitlements(): Promise<EntitlementResponse> {
    const response = await fetch(`${API_BASE_URL}/entitlements/me`, {
      method: 'GET',
      headers: this.getAuthHeader(),
    });
    return this.handleResponse<EntitlementResponse>(response);
  }

  static async getPlanCatalog(): Promise<Record<string, PlanDefinition>> {
    const response = await fetch(`${API_BASE_URL}/plans`, {
      method: 'GET',
      headers: {
        'Content-Type': 'application/json',
      },
    });
    return this.handleResponse<Record<string, PlanDefinition>>(response);
  }

  // ========== Billing APIs ==========
  static async createCheckoutSession(data: CheckoutRequest): Promise<CheckoutResponse> {
    const response = await fetch(`${API_BASE_URL}/billing/checkout`, {
      method: 'POST',
      headers: this.getAuthHeader(),
      body: JSON.stringify(data),
    });
    return this.handleResponse<CheckoutResponse>(response);
  }

  static async getSubscription(tenantId: string): Promise<SubscriptionResponse> {
    const response = await fetch(`${API_BASE_URL}/billing/subscription/${tenantId}`, {
      method: 'GET',
      headers: this.getAuthHeader(),
    });
    return this.handleResponse<SubscriptionResponse>(response);
  }

  static async getInvoices(tenantId: string): Promise<Invoice[]> {
    const response = await fetch(`${API_BASE_URL}/billing/invoices/${tenantId}`, {
      method: 'GET',
      headers: this.getAuthHeader(),
    });
    return this.handleResponse<Invoice[]>(response);
  }

  // ========== Application Settings APIs ==========
  static async getSettings(tenantId: string): Promise<ApplicationSettingResponse[]> {
    const response = await fetch(`${API_BASE_URL}/tenants/${tenantId}/settings`, {
      method: 'GET',
      headers: this.getAuthHeader(),
    });
    return this.handleResponse<ApplicationSettingResponse[]>(response);
  }

  static async getSetting(tenantId: string, key: string): Promise<ApplicationSettingResponse> {
    const response = await fetch(`${API_BASE_URL}/tenants/${tenantId}/settings/${key}`, {
      method: 'GET',
      headers: this.getAuthHeader(),
    });
    return this.handleResponse<ApplicationSettingResponse>(response);
  }

  static async createOrUpdateSetting(
    tenantId: string,
    data: ApplicationSettingRequest
  ): Promise<ApplicationSettingResponse> {
    const response = await fetch(`${API_BASE_URL}/tenants/${tenantId}/settings`, {
      method: 'POST',
      headers: this.getAuthHeader(),
      body: JSON.stringify(data),
    });
    return this.handleResponse<ApplicationSettingResponse>(response);
  }

  static async updateSetting(
    tenantId: string,
    key: string,
    data: ApplicationSettingRequest
  ): Promise<ApplicationSettingResponse> {
    const response = await fetch(`${API_BASE_URL}/tenants/${tenantId}/settings/${key}`, {
      method: 'PUT',
      headers: this.getAuthHeader(),
      body: JSON.stringify(data),
    });
    return this.handleResponse<ApplicationSettingResponse>(response);
  }

  static async deleteSetting(tenantId: string, key: string): Promise<void> {
    const response = await fetch(`${API_BASE_URL}/tenants/${tenantId}/settings/${key}`, {
      method: 'DELETE',
      headers: this.getAuthHeader(),
    });
    return this.handleResponse<void>(response);
  }

  static async bulkUpdateSettings(
    tenantId: string,
    data: ApplicationSettingRequest[]
  ): Promise<ApplicationSettingResponse[]> {
    const response = await fetch(`${API_BASE_URL}/tenants/${tenantId}/settings/bulk`, {
      method: 'POST',
      headers: this.getAuthHeader(),
      body: JSON.stringify(data),
    });
    return this.handleResponse<ApplicationSettingResponse[]>(response);
  }

  // ========== Platform Admin Settings ==========
  static async getPlatformSettings(): Promise<ApplicationSettingResponse[]> {
    const response = await fetch(`${API_BASE_URL}/platform/settings`, {
      headers: this.getAuthHeader(),
    });
    return this.handleResponse<ApplicationSettingResponse[]>(response);
  }

  static async getPlatformSetting(key: string): Promise<ApplicationSettingResponse> {
    const response = await fetch(`${API_BASE_URL}/platform/settings/${key}`, {
      headers: this.getAuthHeader(),
    });
    return this.handleResponse<ApplicationSettingResponse>(response);
  }

  static async createPlatformSetting(data: ApplicationSettingRequest): Promise<ApplicationSettingResponse> {
    const response = await fetch(`${API_BASE_URL}/platform/settings`, {
      method: 'POST',
      headers: this.getAuthHeader(),
      body: JSON.stringify(data),
    });
    return this.handleResponse<ApplicationSettingResponse>(response);
  }

  static async updatePlatformSetting(key: string, data: ApplicationSettingRequest): Promise<ApplicationSettingResponse> {
    const response = await fetch(`${API_BASE_URL}/platform/settings/${key}`, {
      method: 'PUT',
      headers: this.getAuthHeader(),
      body: JSON.stringify(data),
    });
    return this.handleResponse<ApplicationSettingResponse>(response);
  }

  static async deletePlatformSetting(key: string): Promise<void> {
    const response = await fetch(`${API_BASE_URL}/platform/settings/${key}`, {
      method: 'DELETE',
      headers: this.getAuthHeader(),
    });
    if (!response.ok) {
      throw new Error('Failed to delete platform setting');
    }
  }

  static async bulkUpdatePlatformSettings(data: ApplicationSettingRequest[]): Promise<ApplicationSettingResponse[]> {
    const response = await fetch(`${API_BASE_URL}/platform/settings/bulk`, {
      method: 'POST',
      headers: this.getAuthHeader(),
      body: JSON.stringify(data),
    });
    return this.handleResponse<ApplicationSettingResponse[]>(response);
  }

  static async switchStripeMode(mode: 'test' | 'live'): Promise<{ message: string; mode: string }> {
    const response = await fetch(`${API_BASE_URL}/platform/settings/stripe/switch-mode`, {
      method: 'POST',
      headers: this.getAuthHeader(),
      body: JSON.stringify({ mode }),
    });
    return this.handleResponse<{ message: string; mode: string }>(response);
  }

  static async getCurrentStripeMode(): Promise<{ mode: string }> {
    const response = await fetch(`${API_BASE_URL}/platform/settings/stripe/current-mode`, {
      headers: this.getAuthHeader(),
    });
    return this.handleResponse<{ mode: string }>(response);
  }

  static async refreshStripeConfig(): Promise<{ message: string; mode: string; configuredPlans: string[]; planCount: number }> {
    const response = await fetch(`${API_BASE_URL}/platform/settings/stripe/refresh`, {
      method: 'POST',
      headers: this.getAuthHeader(),
    });
    return this.handleResponse<{ message: string; mode: string; configuredPlans: string[]; planCount: number }>(response);
  }

  static async getStripeConsistency(): Promise<StripeConsistencyReport> {
    const response = await fetch(`${API_BASE_URL}/platform/settings/stripe/consistency`, {
      headers: this.getAuthHeader(),
    });
    return this.handleResponse<StripeConsistencyReport>(response);
  }

  static async runStripeConsistencyCheck(): Promise<StripeConsistencyReport> {
    const response = await fetch(`${API_BASE_URL}/platform/settings/stripe/consistency/check`, {
      method: 'POST',
      headers: this.getAuthHeader(),
    });
    return this.handleResponse<StripeConsistencyReport>(response);
  }

  /** Public: the active Stripe mode as configured in the backend (no auth required, nothing secret). */
  static async getPublicStripeMode(): Promise<{ mode: StripeMode }> {
    const response = await fetch(`${API_BASE_URL}/billing/stripe-mode`);
    return this.handleResponse<{ mode: StripeMode }>(response);
  }

  static async getStripePlanPrices(): Promise<PlanPriceStatusResponse[]> {
    const response = await fetch(`${API_BASE_URL}/platform/settings/stripe/plans`, {
      headers: this.getAuthHeader(),
    });
    return this.handleResponse<PlanPriceStatusResponse[]>(response);
  }

  static async setPlanActivationStatus(planName: string, active: boolean): Promise<PlanPriceStatusResponse> {
    const response = await fetch(`${API_BASE_URL}/platform/settings/stripe/plans/activation`, {
      method: 'POST',
      headers: this.getAuthHeader(),
      body: JSON.stringify({ planName, active }),
    });
    return this.handleResponse<PlanPriceStatusResponse>(response);
  }

  static async getAvailablePlans(): Promise<StripePlanResponse[]> {
    const response = await fetch(`${API_BASE_URL}/billing/plans`, {
      headers: this.getAuthHeader(),
    });
    return this.handleResponse<StripePlanResponse[]>(response);
  }

  // ========== Health Check ==========
  static async checkHealth(): Promise<{ status: string; application: string }> {
    const response = await fetch(`${API_BASE_URL}/health`);
    return this.handleResponse<{ status: string; application: string }>(response);
  }

  // ========== Generic HTTP Methods ==========
  static async get<T>(path: string): Promise<T> {
    const url = path.startsWith('http') ? path : `${API_BASE_URL}${path}`;
    const response = await fetch(url, {
      method: 'GET',
      headers: this.getAuthHeader(),
    });
    return this.handleResponse<T>(response);
  }

  static async post<T>(path: string, data?: any): Promise<T> {
    const url = path.startsWith('http') ? path : `${API_BASE_URL}${path}`;
    const response = await fetch(url, {
      method: 'POST',
      headers: this.getAuthHeader(),
      body: data ? JSON.stringify(data) : undefined,
    });
    return this.handleResponse<T>(response);
  }

  static async put<T>(path: string, data?: any): Promise<T> {
    const url = path.startsWith('http') ? path : `${API_BASE_URL}${path}`;
    const response = await fetch(url, {
      method: 'PUT',
      headers: this.getAuthHeader(),
      body: data ? JSON.stringify(data) : undefined,
    });
    return this.handleResponse<T>(response);
  }

  static async delete<T>(path: string): Promise<T> {
    const url = path.startsWith('http') ? path : `${API_BASE_URL}${path}`;
    const response = await fetch(url, {
      method: 'DELETE',
      headers: this.getAuthHeader(),
    });
    return this.handleResponse<T>(response);
  }
}
