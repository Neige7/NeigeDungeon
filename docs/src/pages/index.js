import React from 'react';
import Layout from '@theme/Layout';
import Link from '@docusaurus/Link';
import useDocusaurusContext from '@docusaurus/useDocusaurusContext';
import styles from './index.module.css';

const sponsors = [
  ['ki', 2200],
  ['11', 500],
  ['fake', 426],
  ['今夕', 100],
  ['扎啤奶蛙', 100],
  ['云', 100],
  ['午夜', 100],
  ['枕头', 100],
  ['绝世嘉豪', 100],
];

export default function Home() {
  const {siteConfig, i18n} = useDocusaurusContext();
  const en = i18n.currentLocale === 'en';
  const t = (zh, english) => en ? english : zh;
  const sponsorTitle = t('赞助致谢', 'Sponsors');
  const routes = [
    ['config', '一张地图，多套玩法', 'One map, multiple encounters', '地图与玩法如何关联，门票、人数和奖励分别写在哪里。', 'Connect a map to its encounters and set party limits, tickets and rewards.'],
    ['encounters', '走进回声石室', 'Explore the Echo Chamber', '穿过三间石室，编排守卫、机关、宝箱和首领。', 'Follow the route through guards, a lodestone, a chest and the final boss.'],
    ['studio', '在游戏里制作', 'Edit in game', '选点、预览、检查草稿，再发布到下一局。', 'Choose positions, preview terrain and publish a checked draft for new runs.'],
    ['operations', '带队与返程', 'Manage a party', '设置排队、复活与掉线留位，处理退票和返程。', 'Set queues, revives and reconnect windows. Recover refunds and return trips.'],
    ['scale', '预备世界与区块名单', 'World reserves and chunks', '提前准备热门地图，控制持续走刻的范围。', 'Prepare popular maps in advance and choose which chunks stay active.'],
    ['server-api', '接入附属插件', 'Integrate another plugin', '领取独立世界，查询进度，监听事件并安全回收。', 'Claim a world, inspect progress, listen for events and release instances.'],
  ];
  return <Layout title={t('副本手册', 'Dungeon manual')} description={t('在 Paper 上创建独立的单人和组队副本。', 'Create private solo and party dungeons on Paper.')}>
    <main className={styles.main}>
      <section className={styles.hero}>
        <div>
          <div className={styles.label}>PAPER 1.20.1 &nbsp; / &nbsp; 26.3 &nbsp; · &nbsp; v{siteConfig.customFields.version}</div>
          <h1>NeigeDungeon</h1>
          <p>{t('为每支队伍打开一座独立的地牢。在石砖平台上向东走八格，完成第一局。再试着加入机关、怪物波次和首领。', 'Give each party a private dungeon. Start with an eight-block walk, then build a challenge with puzzles, waves and a boss.')}</p>
          <div className={styles.buttons}>
            <Link className="button button--primary" to="/getting-started/">{t('安装并开第一局', 'Run your first dungeon')}</Link>
            <Link to="/recipes/">{t('下载示例与地图', 'Examples and maps')} →</Link>
            <a href="#sponsors">{sponsorTitle}</a>
          </div>
        </div>
        <img className={styles.screen} src={require('../../images/party.png').default} alt={t('NeigeEngine 组队大厅', 'Party screen in NeigeEngine')}/>
      </section>
      <section className={styles.routes}>
        {routes.map(([path, zh, english, detail, description], i) =>
          <Link key={path} to={'/' + path + '/'}>
            <span>0{i + 1}</span><h2>{t(zh, english)}</h2><p>{t(detail, description)}</p>
          </Link>)}
      </section>
      <section className={styles.sponsors} aria-labelledby="sponsors">
        <h2 id="sponsors">{sponsorTitle}</h2>
        <p>{t('感谢以下朋友的慷慨捐赠！每笔捐赠同时支持 NeigeEngine、NeigeMobs、NeigeDungeon 和 NeigeAttribute 的开发与维护。', 'Thank you to our sponsors! Each donation helps us develop and maintain NeigeEngine, NeigeMobs, NeigeDungeon and NeigeAttribute.')}</p>
        <dl>
          {sponsors.map(([sponsor, amount]) => <div key={sponsor}>
            <dt>{sponsor}</dt>
            <dd>{t(amount + ' 元', 'CNY ' + amount)}</dd>
          </div>)}
        </dl>
        <Link className="button button--outline button--primary" href="https://ifdian.net/a/Neige">
          {t('在爱发电支持 Neige', 'Support Neige on Afdian')} <span aria-hidden="true">↗</span>
        </Link>
      </section>
    </main>
  </Layout>;
}
