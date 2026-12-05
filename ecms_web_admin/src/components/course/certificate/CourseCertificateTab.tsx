// src/components/course/certificate/CourseCertificateTab.tsx
import { useCallback, useEffect, useMemo, useState } from 'react';
import {
  Alert,
  Button,
  Dropdown,
  Input,
  Modal,
  Popconfirm,
  Select,
  Space,
  Table,
  Tag,
  Tooltip,
  Typography,
} from 'antd';
import type { ColumnsType } from 'antd/es/table';
import {
  PlusOutlined,
  EditOutlined,
  DeleteOutlined,
  SendOutlined,
  CheckCircleOutlined,
  StopOutlined,
  FilePdfOutlined,
  ReloadOutlined,
  SafetyCertificateOutlined,
} from '@ant-design/icons';
import dayjs from 'dayjs';
import toast from 'react-hot-toast';

import { enrollmentApi } from '@/services/api/enrollment';
import { issuedDocumentApi } from '../../../services/api/certificate/issuedDocumentApi';
import type { EnrollmentResponse } from '@/services/types/enrollment';
import type {
  IssuedDocumentResponse,
  IssuedDocumentStatus,
  DocumentKind,
  IssueDocumentRequest,
  UpdateDraftDocumentRequest,
} from  '../../../services/types/cetificate/issuedDocument';
import { useAuth } from '@/hooks/useAuth';
import { showError } from '@/utils/errorHelper';
import IssuedDocumentFormDrawer from './IssuedDocumentFormDrawer';

const { Text } = Typography;

const STATUS_META: Record<
  IssuedDocumentStatus,
  { color: string; label: string }
> = {
  DRAFT: { color: 'default', label: 'Bản nháp' },
  PENDING_APPROVAL: { color: 'orange', label: 'Chờ phê duyệt' },
  ISSUED: { color: 'green', label: 'Đã phát hành' },
  REVOKED: { color: 'red', label: 'Đã thu hồi' },
};

interface Props {
  courseId: number;
  certificateTypeId?: number;
}

const CourseCertificateTab = ({ courseId, certificateTypeId }: Props) => {
  const { isAdmin, hasRole } = useAuth();
  const canPublishOrRevoke = isAdmin() || hasRole('ACADEMIC_ADMIN');

  const [loading, setLoading] = useState(false);
  const [bulkLoading, setBulkLoading] = useState(false);
  const [savingDrawer, setSavingDrawer] = useState(false);
  const [actionDocId, setActionDocId] = useState<number | null>(null);

  const [completedEnrollments, setCompletedEnrollments] = useState<EnrollmentResponse[]>([]);
  const [documents, setDocuments] = useState<IssuedDocumentResponse[]>([]);
  const [statusFilter, setStatusFilter] = useState<IssuedDocumentStatus | 'ALL'>('ALL');
  const [kindFilter, setKindFilter] = useState<DocumentKind | 'ALL'>('ALL');

  // Drawer state
  const [drawerOpen, setDrawerOpen] = useState(false);
  const [editingDoc, setEditingDoc] = useState<IssuedDocumentResponse | null>(null);
  const [targetEnrollment, setTargetEnrollment] = useState<EnrollmentResponse | null>(null);
  const [drawerDefaultKind, setDrawerDefaultKind] = useState<DocumentKind>('CERTIFICATE');

  // Revoke modal state
  const [revokeDoc, setRevokeDoc] = useState<IssuedDocumentResponse | null>(null);
  const [revokeReason, setRevokeReason] = useState('');
  const [revoking, setRevoking] = useState(false);

  const loadData = useCallback(async () => {
    setLoading(true);
    try {
      const [enrollPage, docs] = await Promise.all([
        enrollmentApi.search({
          courseId,
          status: 'COMPLETED',
          page: 0,
          size: 200,
        }),
        issuedDocumentApi.getByCourse(courseId),
      ]);
      setCompletedEnrollments(enrollPage.content ?? []);
      setDocuments(docs ?? []);
    } catch (err) {
      showError(err, 'Không tải được dữ liệu chứng chỉ & bảng điểm');
    } finally {
      setLoading(false);
    }
  }, [courseId]);

  useEffect(() => {
    void loadData();
  }, [loadData]);

  // Danh sách học viên đã COMPLETED nhưng chưa có bản nháp/văn bằng nào
  const unissuedEnrollments = useMemo(() => {
    const issuedEnrollmentIds = new Set(documents.map((d) => d.enrollmentId));
    return completedEnrollments.filter((e) => !issuedEnrollmentIds.has(e.enrollmentId));
  }, [completedEnrollments, documents]);

  const filteredDocuments = useMemo(() => {
    return documents.filter((d) => {
      if (statusFilter !== 'ALL' && d.status !== statusFilter) return false;
      if (kindFilter !== 'ALL' && d.documentKind !== kindFilter) return false;
      return true;
    });
  }, [documents, statusFilter, kindFilter]);

  const openCreateDrawer = (enrollment: EnrollmentResponse, kind: DocumentKind = 'CERTIFICATE') => {
    setEditingDoc(null);
    setTargetEnrollment(enrollment);
    setDrawerDefaultKind(kind);
    setDrawerOpen(true);
  };

  const openEditDrawer = (doc: IssuedDocumentResponse) => {
    setTargetEnrollment(null);
    setEditingDoc(doc);
    setDrawerOpen(true);
  };

  const handleCreateDraft = async (payload: IssueDocumentRequest) => {
    setSavingDrawer(true);
    try {
      await issuedDocumentApi.createDraft(payload);
      toast.success('Đã tạo bản nháp thành công');
      setDrawerOpen(false);
      await loadData();
    } catch (err) {
      showError(err, 'Không thể tạo bản nháp');
    } finally {
      setSavingDrawer(false);
    }
  };

  const handleUpdateDraft = async (id: number, payload: UpdateDraftDocumentRequest) => {
    setSavingDrawer(true);
    try {
      await issuedDocumentApi.updateDraft(id, payload);
      toast.success('Đã cập nhật bản nháp');
      setDrawerOpen(false);
      await loadData();
    } catch (err) {
      showError(err, 'Không thể cập nhật bản nháp');
    } finally {
      setSavingDrawer(false);
    }
  };

  const handleDeleteDraft = async (id: number) => {
    setActionDocId(id);
    try {
      await issuedDocumentApi.deleteDraft(id);
      toast.success('Đã xóa bản nháp');
      await loadData();
    } catch (err) {
      showError(err, 'Không thể xóa bản nháp');
    } finally {
      setActionDocId(null);
    }
  };

  const handleSubmitApproval = async (doc: IssuedDocumentResponse) => {
    setActionDocId(doc.id);
    try {
      await issuedDocumentApi.submitForApproval(doc.id, {
        title: `Phê duyệt ${doc.documentKind === 'TRANSCRIPT' ? 'bảng điểm' : 'chứng chỉ'} ${doc.documentNo} - ${doc.studentName}`,
      });
      toast.success('Đã gửi yêu cầu phê duyệt tới Quản trị viên');
      await loadData();
    } catch (err) {
      showError(err, 'Không thể gửi yêu cầu phê duyệt');
    } finally {
      setActionDocId(null);
    }
  };

  const handlePublishDirect = async (doc: IssuedDocumentResponse) => {
    setActionDocId(doc.id);
    try {
      await issuedDocumentApi.publish(doc.id);
      toast.success('Đã phát hành chính thức và xuất file PDF');
      await loadData();
    } catch (err) {
      showError(err, 'Không thể phát hành văn bằng');
    } finally {
      setActionDocId(null);
    }
  };

  const handleBulkCreateDrafts = async (kind: DocumentKind) => {
    setBulkLoading(true);
    try {
      const created = await issuedDocumentApi.issueBulkForCourse(courseId, {
        documentKind: kind,
        asDraft: true,
      });
      toast.success(`Đã khởi tạo ${created.length} bản nháp cho học viên hoàn thành`);
      await loadData();
    } catch (err) {
      showError(err, 'Không thể khởi tạo hàng loạt');
    } finally {
      setBulkLoading(false);
    }
  };

  const handleDownloadPdf = async (doc: IssuedDocumentResponse) => {
    setActionDocId(doc.id);
    try {
      const blob = await issuedDocumentApi.downloadPdfBlob(doc.id);
      const url = URL.createObjectURL(blob);
      window.open(url, '_blank', 'noopener,noreferrer');
      setTimeout(() => URL.revokeObjectURL(url), 10000);
    } catch (err) {
      showError(err, 'Không thể tải tệp PDF');
    } finally {
      setActionDocId(null);
    }
  };

  const handleConfirmRevoke = async () => {
    if (!revokeDoc || !revokeReason.trim()) {
      toast.error('Vui lòng nhập lý do thu hồi');
      return;
    }
    setRevoking(true);
    try {
      await issuedDocumentApi.revoke(revokeDoc.id, { reason: revokeReason.trim() });
      toast.success('Đã thu hồi văn bằng');
      setRevokeDoc(null);
      setRevokeReason('');
      await loadData();
    } catch (err) {
      showError(err, 'Không thể thu hồi văn bằng');
    } finally {
      setRevoking(false);
    }
  };

  const columns: ColumnsType<IssuedDocumentResponse> = [
    {
      title: 'Số hiệu',
      dataIndex: 'documentNo',
      width: 175,
      render: (no: string, row) => (
        <div>
          <div className="font-mono text-xs font-semibold text-slate-800">{no}</div>
          <Tag
            color={row.documentKind === 'CERTIFICATE' ? 'blue' : 'cyan'}
            className="!mt-1 !text-[11px]"
          >
            {row.documentKind === 'CERTIFICATE' ? 'Chứng chỉ' : 'Bảng điểm'}
          </Tag>
        </div>
      ),
    },
    {
      title: 'Học viên',
      render: (_, row) => (
        <div>
          <div className="font-semibold text-slate-800">{row.studentName}</div>
          <Text type="secondary" className="text-xs">
            {row.studentCode} • Ghi danh #{row.enrollmentId}
          </Text>
        </div>
      ),
    },
    {
      title: 'Điểm chi tiết',
      dataIndex: 'scores',
      render: (scores?: Record<string, unknown>) => {
        const entries = Object.entries(scores ?? {});
        if (!entries.length) return <Text type="secondary">Chưa nhập điểm</Text>;
        return (
          <div className="flex flex-wrap gap-1">
            {entries.map(([k, v]) => (
              <Tag key={k} className="!m-0 text-xs">
                {k}: <strong>{String(v)}</strong>
              </Tag>
            ))}
          </div>
        );
      },
    },
    {
      title: 'CEFR / Kết quả',
      width: 150,
      render: (_, row) => (
        <Space size={4} wrap>
          {row.cefrLevel && <Tag color="geekblue">{row.cefrLevel}</Tag>}
          {row.overallResult && (
            <Tag color={row.overallResult === 'FAILED' ? 'red' : 'purple'}>
              {row.overallResult}
            </Tag>
          )}
          {!row.cefrLevel && !row.overallResult && <Text type="secondary">—</Text>}
        </Space>
      ),
    },
    {
      title: 'Trạng thái',
      dataIndex: 'status',
      width: 150,
      render: (status: IssuedDocumentStatus, row) => (
        <div>
          <Tag color={STATUS_META[status]?.color}>{STATUS_META[status]?.label}</Tag>
          {row.issuedAt && (
            <div className="text-[11px] text-slate-400 mt-0.5">
              Cấp: {dayjs(row.issuedAt).format('DD/MM/YYYY')}
            </div>
          )}
        </div>
      ),
    },
    {
      title: 'Thao tác',
      fixed: 'right',
      width: 170,
      render: (_, row) => {
        const busy = actionDocId === row.id;
        return (
          <Space size={4}>
            {row.status === 'DRAFT' && (
              <>
                <Tooltip title="Nhập điểm / Sửa bản nháp">
                  <Button
                    size="small"
                    icon={<EditOutlined />}
                    onClick={() => openEditDrawer(row)}
                  />
                </Tooltip>
                <Popconfirm
                  title="Gửi phê duyệt văn bằng?"
                  description="Sau khi gửi, bản nháp sẽ khóa chỉnh sửa cho tới khi được duyệt."
                  okText="Gửi duyệt"
                  cancelText="Hủy"
                  onConfirm={() => void handleSubmitApproval(row)}
                >
                  <Tooltip title="Gửi yêu cầu phê duyệt">
                    <Button
                      size="small"
                      type="primary"
                      ghost
                      icon={<SendOutlined />}
                      loading={busy}
                    />
                  </Tooltip>
                </Popconfirm>
                {canPublishOrRevoke && (
                  <Popconfirm
                    title="Phát hành trực tiếp ngay?"
                    description="Bỏ qua bước chờ duyệt và xuất bản PDF có mã QR ngay."
                    okText="Phát hành"
                    cancelText="Hủy"
                    onConfirm={() => void handlePublishDirect(row)}
                  >
                    <Tooltip title="Phát hành ngay (Admin)">
                      <Button
                        size="small"
                        icon={<CheckCircleOutlined />}
                        loading={busy}
                      />
                    </Tooltip>
                  </Popconfirm>
                )}
                <Popconfirm
                  title="Xóa bản nháp này?"
                  okText="Xóa"
                  cancelText="Hủy"
                  okButtonProps={{ danger: true }}
                  onConfirm={() => void handleDeleteDraft(row.id)}
                >
                  <Tooltip title="Xóa nháp">
                    <Button size="small" danger icon={<DeleteOutlined />} loading={busy} />
                  </Tooltip>
                </Popconfirm>
              </>
            )}

            {row.status === 'PENDING_APPROVAL' && canPublishOrRevoke && (
              <Popconfirm
                title="Chốt phát hành văn bằng này?"
                okText="Phát hành"
                cancelText="Hủy"
                onConfirm={() => void handlePublishDirect(row)}
              >
                <Tooltip title="Phát hành ngay">
                  <Button
                    size="small"
                    type="primary"
                    icon={<CheckCircleOutlined />}
                    loading={busy}
                  />
                </Tooltip>
              </Popconfirm>
            )}

            {(row.status === 'ISSUED' || row.status === 'REVOKED') && (
              <Tooltip title="Xem / Tải PDF">
                <Button
                  size="small"
                  icon={<FilePdfOutlined />}
                  loading={busy}
                  onClick={() => void handleDownloadPdf(row)}
                />
              </Tooltip>
            )}

            {row.status === 'ISSUED' && canPublishOrRevoke && (
              <Tooltip title="Thu hồi văn bằng">
                <Button
                  size="small"
                  danger
                  icon={<StopOutlined />}
                  onClick={() => {
                    setRevokeDoc(row);
                    setRevokeReason('');
                  }}
                />
              </Tooltip>
            )}
          </Space>
        );
      },
    },
  ];

  return (
    <div className="space-y-4">
      {!certificateTypeId && (
        <Alert
          type="warning"
          showIcon
          message="Khóa học này chưa gắn Loại chứng chỉ mặc định (certificateTypeId). Bạn vẫn có thể tạo Bảng điểm (TRANSCRIPT) hoặc gắn loại chứng chỉ ở tab Tổng quan trước khi phát hành Chứng chỉ."
        />
      )}

      {/* Thanh công cụ */}
      <div className="flex flex-wrap items-center justify-between gap-3">
        <Space wrap>
          <Select
            value={kindFilter}
            onChange={setKindFilter}
            style={{ width: 165 }}
            options={[
              { value: 'ALL', label: 'Tất cả loại' },
              { value: 'CERTIFICATE', label: 'Chứng chỉ' },
              { value: 'TRANSCRIPT', label: 'Bảng điểm' },
            ]}
          />
          <Select
            value={statusFilter}
            onChange={setStatusFilter}
            style={{ width: 175 }}
            options={[
              { value: 'ALL', label: 'Tất cả trạng thái' },
              { value: 'DRAFT', label: 'Bản nháp' },
              { value: 'PENDING_APPROVAL', label: 'Chờ phê duyệt' },
              { value: 'ISSUED', label: 'Đã phát hành' },
              { value: 'REVOKED', label: 'Đã thu hồi' },
            ]}
          />
        </Space>

        <Space wrap>
          {unissuedEnrollments.length > 0 && (
            <Dropdown
              menu={{
                items: unissuedEnrollments.map((enr) => ({
                  key: enr.enrollmentId,
                  label: `${enr.studentName || `#${enr.enrollmentId}`} (${enr.studentCode || 'HV'})`,
                  onClick: () => openCreateDrawer(enr, 'CERTIFICATE'),
                })),
              }}
            >
              <Button type="primary" icon={<PlusOutlined />}>
                Tạo nháp cho 1 học viên ({unissuedEnrollments.length})
              </Button>
            </Dropdown>
          )}

          <Dropdown
            menu={{
              items: [
                {
                  key: 'CERTIFICATE',
                  label: 'Tạo nháp Chứng chỉ hàng loạt',
                  onClick: () => void handleBulkCreateDrafts('CERTIFICATE'),
                },
                {
                  key: 'TRANSCRIPT',
                  label: 'Tạo nháp Bảng điểm hàng loạt',
                  onClick: () => void handleBulkCreateDrafts('TRANSCRIPT'),
                },
              ],
            }}
          >
            <Button
              icon={<SafetyCertificateOutlined />}
              loading={bulkLoading}
              disabled={completedEnrollments.length === 0}
            >
              Tạo nháp hàng loạt
            </Button>
          </Dropdown>

          <Button icon={<ReloadOutlined />} onClick={() => void loadData()}>
            Tải lại
          </Button>
        </Space>
      </div>

      {/* Bảng danh sách văn bằng */}
      <Table
        rowKey="id"
        columns={columns}
        dataSource={filteredDocuments}
        loading={loading}
        pagination={{ pageSize: 15, showSizeChanger: true }}
        scroll={{ x: 960 }}
        locale={{
          emptyText: (
            <Text type="secondary">
              Chưa có bản nháp hoặc chứng chỉ/bảng điểm nào được tạo cho khóa học này.
            </Text>
          ),
        }}
      />

      {/* Drawer tạo / sửa bản nháp & nhập điểm chi tiết */}
      <IssuedDocumentFormDrawer
        open={drawerOpen}
        loading={savingDrawer}
        editingDoc={editingDoc}
        targetEnrollment={targetEnrollment}
        defaultKind={drawerDefaultKind}
        onCancel={() => {
          setDrawerOpen(false);
          setEditingDoc(null);
          setTargetEnrollment(null);
        }}
        onCreateDraft={handleCreateDraft}
        onUpdateDraft={handleUpdateDraft}
      />

      {/* Modal nhập lý do thu hồi */}
      <Modal
        title={`Thu hồi văn bằng ${revokeDoc?.documentNo ?? ''}`}
        open={Boolean(revokeDoc)}
        confirmLoading={revoking}
        okText="Xác nhận thu hồi"
        okButtonProps={{ danger: true }}
        cancelText="Hủy"
        onCancel={() => setRevokeDoc(null)}
        onOk={() => void handleConfirmRevoke()}
      >
        <div className="space-y-2 pt-1">
          <p className="text-slate-600 text-sm m-0">
            Hành động này sẽ vô hiệu hóa mã QR xác thực của học viên{' '}
            <strong>{revokeDoc?.studentName}</strong>.
          </p>
          <Input.TextArea
            rows={3}
            placeholder="Nhập lý do thu hồi (bắt buộc)..."
            value={revokeReason}
            onChange={(e) => setRevokeReason(e.target.value)}
          />
        </div>
      </Modal>
    </div>
  );
};

export default CourseCertificateTab;