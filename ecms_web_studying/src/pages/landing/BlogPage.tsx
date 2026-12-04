import { Typography } from 'antd';
import { useTranslation } from '@/hooks/useTranslation';
import './landing.css';

const { Title, Paragraph } = Typography;

const sampleArticles = [
  {
    category: 'PHƯƠNG PHÁP HỌC',
    icon: '📘',
    theme: 'habit',
    readTime: '5 phút đọc',
    title: 'Tạo thói quen học tiếng Anh đều đặn chỉ với 20 phút mỗi ngày',
    excerpt:
      'Chia thời gian thành những phiên học ngắn, chọn một mục tiêu cụ thể và ôn lại kiến thức vừa học để duy trì nhịp học bền vững.',
  },
  {
    category: 'KIỂM TRA ĐẦU VÀO',
    icon: '🧭',
    theme: 'placement',
    readTime: '4 phút đọc',
    title: 'Placement Test giúp bạn chọn lớp tiếng Anh phù hợp như thế nào?',
    excerpt:
      'Bài kiểm tra đầu vào giúp nhận diện điểm mạnh, phần cần củng cố và cung cấp cơ sở để trao đổi về mục tiêu học tập tiếp theo.',
  },
  {
    category: 'THANG CEFR',
    icon: '🌱',
    theme: 'cefr',
    readTime: '6 phút đọc',
    title: 'A1 đến C2: hiểu các bậc CEFR để đặt mục tiêu học tập rõ ràng',
    excerpt:
      'Tìm hiểu ý nghĩa của từng nhóm trình độ CEFR và cách dùng khung tham chiếu này để theo dõi tiến bộ qua từng giai đoạn.',
  },
];

export default function BlogPage() {
  const { t } = useTranslation();

  return (
    <div className="public-page blog-page">
      <div className="public-page-head">
        <Title className="public-page-title">{t('blog.title', 'Tin tức')}</Title>
        <Paragraph className="public-page-lead">
          {t('blog.description', 'Gợi ý học tiếng Anh, kiến thức trình độ và cập nhật từ ECMS')}
        </Paragraph>
      </div>

      <div className="blog-grid">
        {sampleArticles.map((article, index) => (
          <article className="blog-card" key={article.title}>
            <div className={`blog-card-art blog-card-art--${article.theme}`} aria-hidden="true">
              <span className="blog-card-art-label">ECMS JOURNAL</span>
              <span className="blog-card-art-orbit" />
              <span className="blog-card-art-icon">{article.icon}</span>
            </div>

            <div className="blog-card-content">
              <div className="blog-card-meta">
                <span className="blog-card-category">{t(`blog.article${index + 1}.category`, article.category)}</span>
                <span>{article.readTime.replace('phút đọc', t('blog.readTime', 'phút đọc'))}</span>
              </div>
              <Title level={2} className="blog-card-title">
                {t(`blog.article${index + 1}.title`, article.title)}
              </Title>
              <Paragraph className="blog-card-excerpt">{t(`blog.article${index + 1}.excerpt`, article.excerpt)}</Paragraph>
            </div>
          </article>
        ))}
      </div>
    </div>
  );
}
