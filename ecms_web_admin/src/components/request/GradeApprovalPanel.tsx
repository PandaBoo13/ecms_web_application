import { useMemo } from 'react';
import { Alert, Badge, Descriptions, Table, Tag, Typography } from 'antd';
import type { ColumnsType } from 'antd/es/table';
import {
  CheckCircleOutlined,
  CloseCircleOutlined,
  FileProtectOutlined,
} from '@ant-design/icons';
import type { RequestDetailResponse } from '@/services/types/request/request';

const { Text, Title } = Typography;

interface GradeSnapshot {
  enrollmentId: number;
  studentCode?: string;
  studentName?: string;
  certificateScore?: number | null;
  finalScore?: number | null;
  absenceCount?: number;
  totalSessions?: number;
  maxAbsencePercent?: number;
  attendanceEligible?: boolean;
  note?: string | null;
}

interface GradeApprovalPayload {
  courseId?: number;
  courseTitle?: string;
  courseCode?: string;
  submittedAt?: string;
  submittedByName?: string;
  maxCertificateScore?: number;
  maxAbsencePercent?: number;
  totalStudents?: number;
  grades?: GradeSnapshot[];
}

interface Props {
  request: RequestDetailResponse;
}

const scoreOf = (row: GradeSnapshot) => row.certificateScore ?? row.finalScore ?? null;

/**
 * Panel hiển thị chi tiết bảng điểm chứng chỉ trong Drawer khi loại yêu cầu là COURSE_GRADE_APPROVAL.
 */
const GradeApprovalPanel = ({ request }: Props) => {
  const payload = request.payload as GradeApprovalPayload | undefined;

  const grades: GradeSnapshot[] = useMemo(
    () => payload?.grades ?? [],
    [payload],
  );

  const maxAbsencePercent = payload?.maxAbsencePercent ?? 20;

  const title =
    request.status === 'APPROVED'
      ? 'Bảng điểm chứng chỉ đã duyệt'
      : request.status === 'PENDING'
        ? 'Bảng điểm chứng chỉ chờ duyệt'
        : 'Bảng điểm chứng chỉ';

  const stats = useMemo(() => {
    let withScore = 0;
    let noScore = 0;
    let attendanceOk = 0;
    let attendanceOver = 0;
    for (const g of grades) {
      if (scoreOf(g) == null) noScore++;
      else withScore++;
      const total = g.totalSessions ?? 0;
      const pct = total > 0 ? ((g.absenceCount ?? 0) / total) * 100 : 0;
      const eligible = typeof g.attendanceEligible === 'boolean' ? g.attendanceEligible : pct <= maxAbsencePercent;
      if (eligible) attendanceOk++;
      else attendanceOver++;
    }
    return { withScore, noScore, attendanceOk, attendanceOver };
  }, [grades, maxAbsencePercent]);

  const columns: ColumnsType<GradeSnapshot> = [
    {
      title: 'Mã HV',
      dataIndex: 'studentCode',
      width: 120,
      render: (v: string) => (
        <span className="font-mono text-xs font-semibold text-slate-700 bg-slate-100 px-2 py-0.5 rounded">
          {v || '—'}
        </span>
      ),
    },
    {
      title: 'Học viên',
      dataIndex: 'studentName',
      ellipsis: true,
      render: (v: string) => <Text strong>{v || '—'}</Text>,
    },
    {
      title: 'Điểm chứng chỉ',
      width: 140,
      align: 'center',
      render: (_, row) => {
        const score = scoreOf(row);
        if (score == null) return <Tag color="orange">Chưa có điểm</Tag>;
        return <Tag color="blue">{score}</Tag>;
      },
    },
    {
      title: 'Vắng / Tổng',
      width: 120,
      align: 'center',
      render: (_, row) => {
        const absence = row.absenceCount ?? 0;
        const total = row.totalSessions ?? 0;
        const percent = total > 0 ? (absence / total) * 100 : 0;
        const over = percent > maxAbsencePercent;
        return (
          <span className={over ? 'text-red-600 font-semibold' : 'text-slate-600'}>
            {absence}/{total}
            {over && <span className="ml-1 text-xs">(Quá {maxAbsencePercent}%)</span>}
          </span>
        );
      },
    },
    {
      title: 'Điều kiện chuyên cần',
      width: 170,
      align: 'center',
      render: (_, row) => {
        const absence = row.absenceCount ?? 0;
        const total = row.totalSessions ?? 0;
        const percent = total > 0 ? (absence / total) * 100 : 0;
        const eligible = typeof row.attendanceEligible === 'boolean'
          ? row.attendanceEligible
          : percent <= maxAbsencePercent;
        return (
          <div>
            {eligible
              ? <Tag color="success" icon={<CheckCircleOutlined />}>Đủ chuyên cần</Tag>
              : <Tag color="error" icon={<CloseCircleOutlined />}>Vượt ngưỡng vắng</Tag>}
            {!eligible && row.note && (
              <div className="text-[11px] text-slate-500 mt-1">{row.note}</div>
            )}
          </div>
        );
      },
    },
  ];

  if (!payload) {
    return (
      <Alert
        type="warning"
        message="Không tìm thấy dữ liệu bảng điểm trong yêu cầu này."
        style={{ marginTop: 16 }}
      />
    );
  }

  return (
    <div style={{ marginTop: 24 }}>
      <div style={{ display: 'flex', alignItems: 'center', gap: 8, marginBottom: 12 }}>
        <FileProtectOutlined style={{ color: '#6366f1', fontSize: 18 }} />
        <Title level={5} style={{ margin: 0, color: '#6366f1' }}>
          {title}
        </Title>
      </div>

      <Descriptions bordered size="small" column={2} style={{ marginBottom: 16 }}>
        {payload.courseTitle && (
          <Descriptions.Item label="Khóa học" span={2}>
            <Text strong>{payload.courseTitle}</Text>
            {payload.courseCode && (
              <Text type="secondary" className="ml-2 text-xs">
                ({payload.courseCode})
              </Text>
            )}
          </Descriptions.Item>
        )}
        {payload.submittedByName && (
          <Descriptions.Item label="Người gửi duyệt">
            {payload.submittedByName}
          </Descriptions.Item>
        )}
        {payload.submittedAt && (
          <Descriptions.Item label="Gửi lúc">
            {new Date(payload.submittedAt).toLocaleString('vi-VN')}
          </Descriptions.Item>
        )}
        <Descriptions.Item label="Vắng tối đa">
          <Tag color="blue">≤ {maxAbsencePercent}%</Tag>
        </Descriptions.Item>
        <Descriptions.Item label="Đã có điểm">
          <Badge count={stats.withScore} color="#2563eb" showZero />
          <Text type="secondary" className="ml-2 text-xs">học viên</Text>
        </Descriptions.Item>
        <Descriptions.Item label="Đủ chuyên cần">
          <Badge count={stats.attendanceOk} color="#22c55e" showZero />
          <Text type="secondary" className="ml-2 text-xs">học viên</Text>
        </Descriptions.Item>
        <Descriptions.Item label="Vượt ngưỡng vắng">
          <Badge count={stats.attendanceOver} color="#ef4444" showZero />
          <Text type="secondary" className="ml-2 text-xs">học viên</Text>
        </Descriptions.Item>
        {stats.noScore > 0 && (
          <Descriptions.Item label="Chưa có điểm" span={2}>
            <Badge count={stats.noScore} color="#f59e0b" showZero />
            <Text type="secondary" className="ml-2 text-xs">học viên</Text>
          </Descriptions.Item>
        )}
      </Descriptions>

      {grades.length > 0 ? (
        <Table<GradeSnapshot>
          rowKey="enrollmentId"
          size="small"
          columns={columns}
          dataSource={grades}
          pagination={{ pageSize: 10, showSizeChanger: false, hideOnSinglePage: true }}
          locale={{ emptyText: 'Không có dữ liệu điểm.' }}
          scroll={{ x: 600 }}
        />
      ) : (
        <Alert
          type="info"
          message="Chưa có dữ liệu chi tiết bảng điểm."
        />
      )}
    </div>
  );
};

export default GradeApprovalPanel;
