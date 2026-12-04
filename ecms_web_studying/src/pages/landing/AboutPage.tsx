import { useEffect, useState } from 'react';
import { Button, Typography } from 'antd';
import {
  ArrowRightOutlined,
  BookOutlined,
  CheckCircleFilled,
  CompassOutlined,
  HeartOutlined,
  PhoneOutlined,
  RocketOutlined,
  SafetyCertificateOutlined,
  TeamOutlined,
} from '@ant-design/icons';
import { useNavigate } from 'react-router-dom';
import LeadRegistrationModal from '@/components/lead/LeadRegistrationModal';
import StudyMascot from '@/components/landing/StudyMascot';
import heroImg from '@/assets/hero-about.svg';
import './landing.css';

const { Title, Paragraph, Text } = Typography;

const tickerItems = [
  '4 năm đồng hành',
  '8000+ học viên',
  'Lộ trình cá nhân hóa',
  'Giảng viên chứng chỉ quốc tế',
  'Hỗ trợ học vụ 24/7',
];

const stats = [
  ['4 năm', 'Kinh nghiệm đào tạo'],
  ['8000+', 'Học viên đã đồng hành'],
  ['50+', 'Giảng viên & trợ giảng'],
  ['95%', 'Học viên hài lòng'],
];

const values = [
  {
    icon: <CompassOutlined />,
    title: 'Đúng lộ trình',
    desc: 'Mỗi học viên có điểm xuất phát, mục tiêu và nhịp học riêng — không học dàn trải.',
  },
  {
    icon: <SafetyCertificateOutlined />,
    title: 'Chuẩn chất lượng',
    desc: 'Chương trình bám sát chuẩn quốc tế, cập nhật thường xuyên và đo lường đầu ra rõ ràng.',
  },
  {
    icon: <HeartOutlined />,
    title: 'Đồng hành tận tâm',
    desc: 'Tư vấn, học vụ và giảng viên cùng theo sát để bạn không bị bỏ lại phía sau.',
  },
  {
    icon: <RocketOutlined />,
    title: 'Tiến bộ thấy rõ',
    desc: 'Mỗi giai đoạn có bài đánh giá, phản hồi cụ thể và hướng đi tiếp theo.',
  },
];

const steps = [
  ['01', 'Đánh giá đầu vào', 'Kiểm tra miễn phí để xác định trình độ và khoảng cách tới mục tiêu.'],
  ['02', 'Xây lộ trình', 'Tư vấn viên đề xuất lớp học, nhịp học và gói phù hợp.'],
  ['03', 'Học & phản hồi', 'Giảng viên theo sát, chữa bài chi tiết và điều chỉnh phương pháp.'],
  ['04', 'Chạm mục tiêu', 'Đánh giá cuối kỳ, nhận phản hồi và định hướng bước tiếp theo.'],
];

export default function AboutPage() {
  const navigate = useNavigate();
  const [leadOpen, setLeadOpen] = useState(false);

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
      <section className="lp-hero">
        <div className="lp-hero-frame-ornaments" aria-hidden="true">
          <span className="lp-frame-ornament lp-frame-ornament--northwest"><CompassOutlined /></span>
          <span className="lp-frame-ornament lp-frame-ornament--northeast"><BookOutlined /></span>
          <span className="lp-frame-ornament lp-frame-ornament--southwest"><BookOutlined /></span>
          <span className="lp-frame-ornament lp-frame-ornament--southeast"><RocketOutlined /></span>
        </div>
        <div className="lp-hero-inner">
          <div className="lp-hero-copy">
            <Title className="lp-hero-title">
              Học tiếng Anh
              <br />
              <span className="lp-highlight">có đích đến rõ ràng.</span>
            </Title>
            <Paragraph className="lp-hero-lead">
              ECMS là nơi mỗi học viên bắt đầu từ đúng trình độ, đi theo lộ trình riêng và được đồng
              hành đến khi chạm mục tiêu. Chúng tôi tin rằng sự tiến bộ bền vững đến từ phương pháp
              đúng và sự quan sát sát sao.
            </Paragraph>
            <div className="lp-hero-actions">
              <Button type="primary" size="large" icon={<ArrowRightOutlined />} onClick={() => navigate('/courses')}>
                Khám phá khóa học
              </Button>
              <Button size="large" className="lp-btn-ghost" icon={<PhoneOutlined />} onClick={() => navigate('/contact')}>
                Liên hệ tư vấn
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
              <strong>8000+</strong>
              <span>Học viên đã lựa chọn ECMS làm điểm khởi đầu.</span>
            </div>
            <div className="lp-art-card lp-art-chip">
              <TeamOutlined /> Giảng viên & trợ giảng cùng đồng hành
            </div>
            <div className="lp-art-sticker">
              <b>A1 → C2</b>
              LỘ TRÌNH
              <br />
              RÕ RÀNG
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
          <div className="lp-stat-strip">
            {stats.map(([value, label]) => (
              <div className="lp-stat-cell" key={label}>
                <span className="lp-stat-value">{value}</span>
                <span className="lp-stat-label">{label}</span>
              </div>
            ))}
          </div>
        </section>

        <section className="lp-section lp-reveal">
          <div className="lp-section-head">
            <div>
              <Title level={2} className="lp-section-title">Học đúng, không học dàn trải</Title>
            </div>
          </div>

          <div className="lp-story-grid">
            <div className="lp-card lp-story-main">
              <p className="lp-story-quote">
                “Không có lộ trình nào phù hợp cho tất cả. Mỗi người cần một điểm khởi đầu và một cách
                đi riêng.”
              </p>
              <Paragraph className="lp-story-body">
                Nhiều người học tiếng Anh mất thời gian vì bắt đầu sai trình độ hoặc thiếu định hướng
                rõ ràng. ECMS ra đời để thay đổi điều đó: lấy kết quả đánh giá đầu vào làm nền tảng,
                sau đó thiết kế lộ trình phù hợp cho từng mục tiêu và thời gian biểu.
              </Paragraph>
              <Paragraph className="lp-story-body">
                Từ buổi học đầu tiên đến báo cáo tiến độ, học viên luôn biết mình đang ở đâu, cần làm
                gì tiếp theo và vì sao lại học theo cách đó.
              </Paragraph>
              <ul className="lp-check-list">
                {['Xác định đúng trình độ hiện tại', 'Lộ trình theo mục tiêu cá nhân', 'Theo dõi tiến độ từng giai đoạn', 'Phản hồi và điều chỉnh liên tục'].map((item) => (
                  <li key={item}>
                    <CheckCircleFilled />
                    <Text>{item}</Text>
                  </li>
                ))}
              </ul>
            </div>

            <div className="lp-mission-stack">
              <div className="lp-card lp-mission-card">
                <span className="lp-mission-icon"><CompassOutlined /></span>
                <Title level={4} className="lp-mission-title">Sứ mệnh</Title>
                <Paragraph className="lp-mission-desc">
                  Giúp người học tiếp cận tiếng Anh bằng lộ trình rõ ràng, phương pháp phù hợp và
                  trải nghiệm học tập có động lực.
                </Paragraph>
              </div>
              <div className="lp-card lp-mission-card lp-mission-card--sun">
                <span className="lp-mission-icon"><BookOutlined /></span>
                <Title level={4} className="lp-mission-title">Tầm nhìn</Title>
                <Paragraph className="lp-mission-desc">
                  Trở thành trung tâm đào tạo được tin chọn nhờ chất lượng giảng dạy, sự minh bạch
                  và khả năng đồng hành lâu dài cùng học viên.
                </Paragraph>
              </div>
            </div>
          </div>
        </section>

        <section className="lp-section lp-reveal">
          <div className="lp-section-head lp-section-head--center">
            <div>
              <Title level={2} className="lp-section-title">Điều ECMS giữ vững mỗi ngày</Title>
              <Paragraph className="lp-section-desc">
                Không chỉ là khẩu hiệu — đó là cách chúng tôi thiết kế khóa học, lớp học và trải
                nghiệm của bạn.
              </Paragraph>
            </div>
          </div>
          <div className="lp-notes">
            {values.map((value) => (
              <article className="lp-note" key={value.title}>
                <span className="lp-note-icon">{value.icon}</span>
                <Title level={4} className="lp-note-title">{value.title}</Title>
                <Paragraph className="lp-note-desc">{value.desc}</Paragraph>
              </article>
            ))}
          </div>
        </section>

        <section className="lp-section lp-reveal">
          <div className="lp-section-head">
            <div>
              <Title level={2} className="lp-section-title">Hành trình học tập tại ECMS</Title>
              <Paragraph className="lp-section-desc">
                Bốn bước rõ ràng để bạn bắt đầu đúng chỗ, học đúng cách và đạt mục tiêu.
              </Paragraph>
            </div>
          </div>
          <div className="lp-process">
            {steps.map(([number, title, desc]) => (
              <article className="lp-step" key={number}>
                <span className="lp-step-number">{number}</span>
                <Title level={4} className="lp-step-title">{title}</Title>
                <Paragraph className="lp-step-desc">{desc}</Paragraph>
              </article>
            ))}
          </div>
        </section>
      </main>

      <section className="lp-bottom-cta">
        <div className="lp-bottom-cta-inner">
          <div>
            <Title level={2} className="lp-bottom-title">Sẵn sàng bắt đầu hành trình của bạn?</Title>
            <Paragraph className="lp-bottom-desc">
              Để lại thông tin để làm bài kiểm tra đầu vào miễn phí và nhận lộ trình được thiết kế
              riêng cho bạn.
            </Paragraph>
          </div>
          <div className="lp-bottom-actions">
            <Button type="primary" size="large" className="lp-btn-primary" onClick={() => setLeadOpen(true)}>
              Đăng ký tư vấn
            </Button>
            <Button size="large" className="lp-btn-ghost" onClick={() => navigate('/contact')}>
              Liên hệ ECMS
            </Button>
          </div>
        </div>
      </section>

      <LeadRegistrationModal open={leadOpen} onClose={() => setLeadOpen(false)} />
    </div>
  );
}
