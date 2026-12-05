// src/services/certificate/issuedDocumentApi.ts
import api from '../axiosConfig';
import { API_ENDPOINT } from '@/constants/api-endpoint';
import type { RequestResponse } from '../../types/api';
import type { RequestDetailResponse } from '../../types/request/request';
import type {
  IssuedDocumentResponse,
  IssueDocumentRequest,
  UpdateDraftDocumentRequest,
  SubmitDocumentApprovalRequest,
  RevokeDocumentRequest,
  DocumentVerificationResponse,
  DocumentKind,
  IssuedDocumentStatus,
} from '../../types/cetificate/issuedDocument';

export const issuedDocumentApi = {
  /** 1. Tạo bản nháp bảng điểm / chứng chỉ (DRAFT) */
  createDraft: async (payload: IssueDocumentRequest): Promise<IssuedDocumentResponse> => {
    const { data } = await api.post<RequestResponse<IssuedDocumentResponse>>(
      API_ENDPOINT.ISSUED_DOCUMENT_DRAFT, payload);
    return data.data;
  },

  /** 2. Cập nhật điểm số / xếp loại trên bản nháp (DRAFT) */
  updateDraft: async (
    id: number,
    payload: UpdateDraftDocumentRequest,
  ): Promise<IssuedDocumentResponse> => {
    const { data } = await api.put<RequestResponse<IssuedDocumentResponse>>(
      API_ENDPOINT.ISSUED_DOCUMENT_DRAFT_DETAIL(id), payload);
    return data.data;
  },

  /** 3. Xóa bản nháp (DRAFT) */
  deleteDraft: async (id: number): Promise<void> => {
    await api.delete(API_ENDPOINT.ISSUED_DOCUMENT_DRAFT_DETAIL(id));
  },

  /** 4. Gửi yêu cầu phê duyệt sang module Request (DRAFT -> PENDING_APPROVAL) */
  submitForApproval: async (
    id: number,
    payload?: SubmitDocumentApprovalRequest,
  ): Promise<RequestDetailResponse> => {
    const { data } = await api.post<RequestResponse<RequestDetailResponse>>(
      API_ENDPOINT.ISSUED_DOCUMENT_SUBMIT_APPROVAL(id), payload ?? {});
    return data.data;
  },

  /** 5. Chốt phát hành chính thức bản nháp / chờ duyệt -> ISSUED & sinh PDF */
  publish: async (id: number): Promise<IssuedDocumentResponse> => {
    const { data } = await api.post<RequestResponse<IssuedDocumentResponse>>(
      API_ENDPOINT.ISSUED_DOCUMENT_PUBLISH(id));
    return data.data;
  },

  /** 6. Cấp & phát hành trực tiếp 1 bước cho 1 enrollment (ISSUED) */
  issueDirect: async (payload: IssueDocumentRequest): Promise<IssuedDocumentResponse> => {
    const { data } = await api.post<RequestResponse<IssuedDocumentResponse>>(
      API_ENDPOINT.ISSUED_DOCUMENTS, payload);
    return data.data;
  },

  /** 7. Tạo nháp hoặc cấp hàng loạt cho toàn bộ học viên đã COMPLETED của khóa học */
  issueBulkForCourse: async (
    courseId: number,
    params?: { documentKind?: DocumentKind; asDraft?: boolean },
  ): Promise<IssuedDocumentResponse[]> => {
    const { data } = await api.post<RequestResponse<IssuedDocumentResponse[]>>(
      API_ENDPOINT.ISSUED_DOCUMENTS_BULK_COURSE(courseId),
      null,
      { params },
    );
    return data.data;
  },

  /** 8. Thu hồi văn bằng đã phát hành (ISSUED -> REVOKED) */
  revoke: async (
    id: number,
    payload: RevokeDocumentRequest,
  ): Promise<IssuedDocumentResponse> => {
    const { data } = await api.patch<RequestResponse<IssuedDocumentResponse>>(
      API_ENDPOINT.ISSUED_DOCUMENT_REVOKE(id), payload);
    return data.data;
  },

  /** Xem chi tiết 1 văn bằng */
  getById: async (id: number): Promise<IssuedDocumentResponse> => {
    const { data } = await api.get<RequestResponse<IssuedDocumentResponse>>(
      API_ENDPOINT.ISSUED_DOCUMENT_DETAIL(id));
    return data.data;
  },

  /** Danh sách văn bằng trong 1 khóa học (lọc theo loại & trạng thái) */
  getByCourse: async (
    courseId: number,
    params?: { documentKind?: DocumentKind; status?: IssuedDocumentStatus },
  ): Promise<IssuedDocumentResponse[]> => {
    const { data } = await api.get<RequestResponse<IssuedDocumentResponse[]>>(
      API_ENDPOINT.ISSUED_DOCUMENTS_BY_COURSE(courseId),
      { params },
    );
    return data.data;
  },

  /** Danh sách văn bằng của 1 học viên */
  getByStudent: async (studentId: number): Promise<IssuedDocumentResponse[]> => {
    const { data } = await api.get<RequestResponse<IssuedDocumentResponse[]>>(
      API_ENDPOINT.ISSUED_DOCUMENTS_BY_STUDENT(studentId));
    return data.data;
  },

  /** Danh sách văn bằng của học viên đang đăng nhập */
  getMyDocuments: async (): Promise<IssuedDocumentResponse[]> => {
    const { data } = await api.get<RequestResponse<IssuedDocumentResponse[]>>(
      API_ENDPOINT.ISSUED_DOCUMENTS_MY);
    return data.data;
  },

  /** Tải file PDF văn bằng (trả về Blob để mở tab mới hoặc save file) */
  downloadPdfBlob: async (id: number): Promise<Blob> => {
    const { data } = await api.get<Blob>(
      API_ENDPOINT.ISSUED_DOCUMENT_DOWNLOAD(id),
      { responseType: 'blob' },
    );
    return data;
  },

  /** Xác thực công khai qua mã QR / verificationCode */
  verifyPublic: async (verificationCode: string): Promise<DocumentVerificationResponse> => {
    const { data } = await api.get<RequestResponse<DocumentVerificationResponse>>(
      API_ENDPOINT.ISSUED_DOCUMENT_PUBLIC_VERIFY(verificationCode));
    return data.data;
  },
};