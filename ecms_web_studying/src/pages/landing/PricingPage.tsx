import { useEffect, useState } from 'react';
import { Button, Collapse, Typography } from 'antd';
import {
  ArrowRightOutlined,
  BookOutlined,
  CheckCircleFilled,
  CheckOutlined,
  DollarOutlined,
  SafetyCertificateOutlined,
  SendOutlined,
  StarFilled,
  TeamOutlined,
} from '@ant-design/icons';
import { useNavigate } from 'react-router-dom';
import LeadRegistrationModal from '@/components/lead/LeadRegistrationModal';
import StudyMascot from '@/components/landing/StudyMascot';
import heroImg from '@/assets/hero-pricing.svg';
import './landing.css';

const { Title, Paragraph, Text } = Typography;

const tickerItems = [
  'Học phí minh bạch',
  'Kiểm tra đầu vào miễn phí',
  'Lộ trình cá nhân hóa',
  'Hỗ trợ trong 24h',
  'Ưu đãi học viên cũ',
];

const plans = [
  {
    name: 'Cơ bản',
    subtitle: 'Self-Study',
    price: '2.000.000đ',
    description: 'Tự học linh hoạt với tài liệu và lộ trình có sẵn.',
    features: [
      'Truy cập tài liệu & video online',
      'Kho đề thi và bài tập tự luyện',
      'Hỗ trợ qua cộng đồng học viên',
      'Kiểm tra đầu vào miễn phí',
    ],
    featured: false,
  },
  {
    name: 'Tiêu chuẩn',
    subtitle: 'Blended Learning',
    price: '4.500.000đ',
    description: 'Kết hợp tự học và tương tác cùng giảng viên.',
    features: [
      'Toàn bộ quyền lợi gói Cơ bản',
      'Lớp online tương tác cùng giảng viên',
      'Chấm chữa bài tập và bài viết chi tiết',
      'Báo cáo tiến độ định kỳ',
      'Cam kết đầu ra theo lộ trình',
    ],
    featured: true,
  },
  {
    name: 'Chuyên sâu',
    subtitle: 'Offline & 1-1 Coaching',
    price: '8.500.000đ',
    description: 'Kèm sát 1-1 cho mục tiêu rõ ràng và tiến độ nhanh.',
    features: [
      'Toàn bộ quyền lợi gói Tiêu chuẩn',
      'Học trực tiếp tại trung tâm',
      'Buổi kèm 1-1 giải đáp chuyên sâu',
      'Kế hoạch học tập cá nhân hóa',
      'Hỗ trợ hồ sơ thi chứng chỉ quốc tế',
    ],
    featured: false,
  },
];

const notes = [
  { icon: <DollarOutlined />, title: 'Không chi phí ẩn', desc: 'Bảng giá và quyền lợi được làm rõ trước khi bạn đăng ký.' },
  { icon: <TeamOutlined />, title: 'Tư vấn đúng nhu cầu', desc: 'Gói học được đề xuất sau khi hiểu mục tiêu và thời gian của bạn.' },
  { icon: <SafetyCertificateOutlined />, title: 'Lộ trình rõ ràng', desc: 'Mỗi gói có nội dung, mốc đánh giá và mục tiêu đầu ra cụ thể.' },
  { icon: <CheckCircleFilled />, title: 'Hỗ trợ học vụ', desc: 'Đồng hành từ lúc đăng ký, xếp lớp đến trong quá trình học.' },
];

const faqs = [
  {
    key: '1',
    label: 'Học phí đã bao gồm tài liệu chưa?',
    children:
      'Tùy từng gói đào tạo. Gói Cơ bản bao gồm tài liệu và video online; các gói Tiêu chuẩn và Chuyên sâu có thêm tài liệu lớp học, chữa bài chi tiết và hỗ trợ cá nhân hóa.',
  },
  {
    key: '2',
    label: 'Có thể đóng học phí theo đợt không?',
    children:
      'ECMS có chính sách hỗ trợ linh hoạt theo từng chương trình. Bạn có thể để lại thông tin để tư vấn viên kiểm tra ưu đãi hiện hành và phương án đóng phí phù hợp.',
  },
  {
    key: '3',
    label: 'Làm sao biết mình nên chọn gói nào?',
    children:
      'Bạn có thể làm bài kiểm tra trình độ đầu vào miễn phí. Dựa trên kết quả, mục tiêu và thời gian học, tư vấn viên sẽ đề xuất gói phù hợp.',
  },
  {
    key: '4',
    label: 'Nếu chưa đạt đầu ra thì sao?',
    children:
      'Với các gói có cam kết đầu ra, ECMS có chính sách hỗ trợ học lại hoặc kèm bổ sung theo điều kiện cụ thể của từng chương trình.',
  },
];

export default function PricingPage() {
  const navigate = useNavigate();
  const [modalOpen, setModalOpen] = useState(false);
  const [selectedPlan, setSelectedPlan] = useState('');

  const openConsult = (plan = 'Tư vấn học phí') => {
    setSelectedPlan(plan);
    setModalOpen(true);
  };

  useEffect(() => {
    if (window.matchMedia('(prefers-reduced-motion: reduce)').matches || !('IntersectionObserver' in window)) return;
    const elements = document.querySelectorAll<HTMLElement>('.lp-reveal');
    const observer = new IntersectionObserver(
      (entries, current) => {
        entries.forEach((entry) => {
          if (entry.isIntersecting) {
            entry.target.classList.add('is-revealed');
            current.unobserve(entry.target);
          }
        });
      },
      { threshold: 0.1, rootMargin: '0px 0px -40px 0px' }
    );
    elements.forEach((el) => observer.observe(el));
    return () => observer.disconnect();
  }, []);

  return (
    <div className="lp-page">
      <section className="lp-hero lp-hero--pricing">
        <div className="lp-hero-frame-ornaments" aria-hidden="true">
          <span className="lp-frame-ornament lp-frame-ornament--northwest"><StarFilled /></span>
          <span className="lp-frame-ornament lp-frame-ornament--northeast"><BookOutlined /></span>
          <span className="lp-frame-ornament lp-frame-ornament--southwest"><BookOutlined /></span>
          <span className="lp-frame-ornament lp-frame-ornament--southeast"><StarFilled /></span>
        </div>
        <div className="lp-hero-inner">
          <div className="lp-hero-copy">
            <Title className="lp-hero-title">
              Đầu tư đúng chỗ,
              <br />
              <span className="lp-highlight">tiến bộ đúng hướng.</span>
            </Title>
            <Paragraph className="lp-hero-lead">
              Ba gói học được thiết kế cho ba nhu cầu rất khác nhau. Bạn chỉ cần chọn đích đến —
              ECMS sẽ cùng bạn xây lộ trình và mức đầu tư phù hợp.
            </Paragraph>
            <div className="lp-hero-actions">
              <Button type="primary" size="large" icon={<SendOutlined />} onClick={() => openConsult()}>
                Nhận tư vấn miễn phí
              </Button>
              <Button size="large" className="lp-btn-ghost" onClick={() => navigate('/contact')}>
                Liên hệ trung tâm <ArrowRightOutlined />
              </Button>
            </div>
          </div>

          <div className="lp-hero-art" aria-hidden="true">
            <div className="lp-mascot">
              <StudyMascot className="lp-mascot-svg" bubbleText="HI!" />
            </div>
            <div className="lp-art-card lp-art-photo">
              <img src={heroImg} alt="" />
            </div>
            <div className="lp-art-card lp-art-note">
              <strong>3 gói học</strong>
              <span>Từ tự học đến kèm 1-1, rõ quyền lợi và đầu ra.</span>
            </div>
            <div className="lp-art-card lp-art-chip">
              <StarFilled /> Lộ trình cá nhân hóa sau kiểm tra đầu vào
            </div>
            <div className="lp-art-sticker">
              <b>MINI</b>
              TEST
              <br />
              MIỄN PHÍ
            </div>
          </div>
        </div>
      </section>

      <div className="lp-ticker" aria-hidden="true">
        <div className="lp-ticker-track">
          {[0, 1].map((group) => (
            <div className="lp-ticker-group" key={group}>
              {tickerItems.map((item) => (
                <span className="lp-ticker-item" key={`${group}-${item}`}>
                  <span className="lp-ticker-star">✦</span>
                  {item}
                </span>
              ))}
            </div>
          ))}
        </div>
      </div>

      <main className="lp-shell">
        <section className="lp-section lp-reveal">
          <div className="lp-section-head">
            <div>
              <Title level={2} className="lp-section-title">Chọn gói phù hợp với hành trình của bạn</Title>
              <Paragraph className="lp-section-desc">
                Mỗi gói là một lộ trình hoàn chỉnh, không chỉ là số giờ học. So sánh và chọn cách học
                phù hợp nhất.
              </Paragraph>
            </div>
            <Button type="link" className="lp-section-link" onClick={() => navigate('/courses')}>
              Xem khóa học <ArrowRightOutlined />
            </Button>
          </div>

          <div className="lp-pricing-grid">
            {plans.map((plan) => (
              <article className={`lp-card lp-plan${plan.featured ? ' lp-plan--featured' : ''}`} key={plan.name}>
                {plan.featured && <div className="lp-plan-ribbon">CHỌN NHIỀU NHẤT</div>}
                <Title level={3} className="lp-plan-name">{plan.name}</Title>
                <Text className="lp-plan-sub">{plan.subtitle}</Text>
                <div className="lp-plan-price">
                  {plan.price} <span>/ khóa</span>
                </div>
                <Paragraph className="lp-plan-desc">{plan.description}</Paragraph>
                <div className="lp-plan-divider" />
                <ul className="lp-plan-features">
                  {plan.features.map((feature) => (
                    <li key={feature}>
                      <CheckOutlined />
                      <span>{feature}</span>
                    </li>
                  ))}
                </ul>
                <Button
                  block
                  type={plan.featured ? 'primary' : 'default'}
                  className={plan.featured ? 'lp-plan-btn-primary' : 'lp-btn-outline'}
                  onClick={() => openConsult(plan.name)}
                >
                  Đăng ký tư vấn gói này
                </Button>
              </article>
            ))}
          </div>
        </section>

        <section className="lp-section lp-reveal">
          <div className="lp-section-head lp-section-head--center">
            <div>
              <Title level={2} className="lp-section-title">Học phí rõ ràng, giá trị rõ ràng</Title>
              <Paragraph className="lp-section-desc">
                Chúng tôi muốn bạn biết mình nhận được gì trước khi quyết định đầu tư.
              </Paragraph>
            </div>
          </div>
          <div className="lp-notes">
            {notes.map((note) => (
              <article className="lp-note" key={note.title}>
                <span className="lp-note-icon">{note.icon}</span>
                <Title level={4} className="lp-note-title">{note.title}</Title>
                <Paragraph className="lp-note-desc">{note.desc}</Paragraph>
              </article>
            ))}
          </div>
        </section>

        <section className="lp-section lp-reveal">
          <div className="lp-split">
            <div className="lp-faq-lead">
              <Title level={2} className="lp-section-title">Câu hỏi thường gặp</Title>
              <Paragraph className="lp-section-desc">
                Một vài điều cần biết trước khi đăng ký. Nếu vẫn còn băn khoăn, tư vấn viên ECMS sẵn
                sàng hỗ trợ bạn.
              </Paragraph>
            </div>
            <Collapse items={faqs} defaultActiveKey={['1']} className="lp-faq" expandIconPlacement="end" />
          </div>
        </section>
      </main>

      <section className="lp-bottom-cta">
        <div className="lp-bottom-cta-inner">
          <div>
            <Title level={2} className="lp-bottom-title">Chưa biết bắt đầu từ đâu?</Title>
            <Paragraph className="lp-bottom-desc">
              Làm bài kiểm tra đầu vào miễn phí để biết trình độ hiện tại và nhận đề xuất gói học phù
              hợp từ ECMS.
            </Paragraph>
          </div>
          <div className="lp-bottom-actions">
            <Button type="primary" size="large" className="lp-btn-primary" onClick={() => openConsult('Kiểm tra đầu vào')}>
              Đăng ký kiểm tra miễn phí
            </Button>
            <Button size="large" className="lp-btn-ghost" onClick={() => navigate('/contact')}>
              Liên hệ ECMS
            </Button>
          </div>
        </div>
      </section>

      <LeadRegistrationModal
        open={modalOpen}
        initialCourseTitle={selectedPlan ? `Gói đào tạo: ${selectedPlan}` : 'Tư vấn học phí'}
        onClose={() => setModalOpen(false)}
      />
    </div>
  );
}
