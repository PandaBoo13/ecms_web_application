import { Layout } from 'antd';
import { Link, Outlet } from 'react-router-dom';
import {
  MailOutlined,
  PhoneOutlined,
  EnvironmentOutlined,
} from '@ant-design/icons';
import PublicHeader from './PublicHeader';
import { PUBLIC_MENU } from '@/constants/routes';
import ecmsWordmark from '@/assets/ecms-wordmark.svg';
import { useTranslation } from '@/hooks/useTranslation';

const { Content, Footer } = Layout;

const PublicLayout = () => {
  const { t } = useTranslation();

  return (
    <Layout style={{ minHeight: '100vh', background: 'var(--ecms-cream, #f2f7fd)' }}>
      <PublicHeader />
      <Content style={{ background: 'var(--ecms-cream, #f2f7fd)' }}>
        <Outlet />
      </Content>
      <Footer className="public-footer">
        <div className="public-footer-inner">
          <div className="public-footer-brand">
            <Link to="/" className="public-footer-logo">
              <img src={ecmsWordmark} alt="ECMS" width="114" height="27" />
            </Link>
            <p>
              {t('public.footer.description', 'Trung tâm Anh ngữ ECMS — lộ trình cá nhân hóa từ A1 đến C2, đồng hành cùng bạn trên mọi mục tiêu học tập.')}
            </p>
          </div>

          <nav className="public-footer-nav" aria-label={t('public.footer.nav', 'Liên kết chân trang')}>
            {PUBLIC_MENU.map((item) => (
              <Link key={item.key} to={item.path || '/'}>
                {t(`public.nav.${item.key === '/' ? 'home' : item.key.slice(1)}`, item.label)}
              </Link>
            ))}
          </nav>

          <div className="public-footer-contact">
            <span>
              <PhoneOutlined /> 1900 8888
            </span>
            <span>
              <MailOutlined /> contact@ecms.edu.vn
            </span>
            <span>
              <EnvironmentOutlined /> {t('public.footer.address', 'Quận 9, TP. Hồ Chí Minh')}
            </span>
          </div>
        </div>

        <div className="public-footer-bottom">
          <span>© 2026 ECMS. All rights reserved.</span>
          <span>{t('public.footer.tagline', 'Học đúng lộ trình · Đi đúng mục tiêu')}</span>
        </div>
      </Footer>
    </Layout>
  );
};

export default PublicLayout;
