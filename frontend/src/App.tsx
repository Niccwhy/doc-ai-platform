import { useState } from 'react'
import {
  AppstoreOutlined,
  BellOutlined,
  CheckCircleOutlined,
  ClockCircleOutlined,
  CloudUploadOutlined,
  DashboardOutlined,
  FileDoneOutlined,
  FileSearchOutlined,
  FileTextOutlined,
  InboxOutlined,
  LockOutlined,
  LogoutOutlined,
  MailOutlined,
  PlusOutlined,
  SearchOutlined,
  SettingOutlined,
  UserOutlined,
} from '@ant-design/icons'
import {
  Avatar,
  Badge,
  Breadcrumb,
  Button,
  Card,
  Col,
  ConfigProvider,
  Dropdown,
  Empty,
  Form,
  Input,
  Layout,
  List,
  Menu,
  message,
  Modal,
  Progress,
  Row,
  Segmented,
  Select,
  Space,
  Statistic,
  Table,
  Tag,
  Typography,
  type MenuProps,
  type TableColumnsType,
} from 'antd'
import './App.css'

const { Header, Content, Sider } = Layout
const { Title, Text } = Typography

type ViewKey = 'overview' | 'documents' | 'emails' | 'tasks' | 'templates'
type TaskStatus = '处理中' | '待分配' | '已完成' | '失败'
type Task = {
  id: string
  name: string
  type: string
  status: TaskStatus
  progress: number
  owner: string
  updatedAt: string
  files: number
}
type DocumentRecord = {
  name: string
  category: string
  version: string
  status: string
  time: string
  owner: string
}
type EmailRecord = {
  subject: string
  sender: string
  attachments: string
  status: string
  time: string
}
type TemplateRecord = {
  name: string
  fields: string
  format: string
  updated: string
  used: string
}
type TaskFormValues = { taskName: string; taskType: string }
type LoginValues = { account: string; password: string }

const navItems = [
  { key: 'overview', icon: <DashboardOutlined />, label: '工作台' },
  { key: 'documents', icon: <FileSearchOutlined />, label: '文档库' },
  { key: 'emails', icon: <MailOutlined />, label: '邮件接入' },
  { key: 'tasks', icon: <AppstoreOutlined />, label: '处理任务' },
  { key: 'templates', icon: <FileDoneOutlined />, label: '模板管理' },
]

const tasksSeed: Task[] = [
  { id: 'TK-2408', name: '华东区域采购合同抽取', type: '抽取与模板填表', status: '处理中', progress: 68, owner: '林晓', updatedAt: '刚刚', files: 12 },
  { id: 'TK-2407', name: '供应商准入材料复核', type: '智能文档操作', status: '待分配', progress: 0, owner: '未分配', updatedAt: '8 分钟前', files: 6 },
  { id: 'TK-2406', name: '年度服务协议信息整理', type: '抽取与模板填表', status: '已完成', progress: 100, owner: '周宁', updatedAt: '24 分钟前', files: 8 },
  { id: 'TK-2405', name: '项目验收报告版本核对', type: '智能文档操作', status: '处理中', progress: 35, owner: '陈默', updatedAt: '1 小时前', files: 3 },
  { id: 'TK-2404', name: '框架协议字段抽取', type: '抽取与模板填表', status: '失败', progress: 42, owner: '林晓', updatedAt: '昨天 16:42', files: 4 },
]

const documents: DocumentRecord[] = [
  { name: '华东区域采购合同_2026.pdf', category: '业务合同', version: 'V3', status: '已解析', time: '今天 10:24', owner: '林晓' },
  { name: '供应商准入申请表.docx', category: '准入材料', version: 'V1', status: '解析中', time: '今天 09:56', owner: '周宁' },
  { name: '年度服务协议（修订）.pdf', category: '业务合同', version: 'V2', status: '已解析', time: '昨天 16:18', owner: '陈默' },
  { name: '项目验收记录.xlsx', category: '项目资料', version: 'V1', status: '已解析', time: '昨天 14:02', owner: '林晓' },
]

const emails: EmailRecord[] = [
  { subject: '华东供应商合同更新材料', sender: '采购中心', attachments: '3 个附件', status: '待处理', time: '今天 10:16' },
  { subject: '项目验收文件补充', sender: '项目管理部', attachments: '2 个附件', status: '待处理', time: '今天 09:32' },
  { subject: '服务协议盖章件', sender: '法务支持', attachments: '1 个附件', status: '已导入', time: '昨天 17:48' },
]

const templates: TemplateRecord[] = [
  { name: '采购合同要素登记表.xlsx', fields: '18 个字段', format: 'Excel', updated: '今天 08:40', used: '本周 12 次' },
  { name: '供应商评估报告.docx', fields: '12 个字段', format: 'Word', updated: '昨天 15:20', used: '本周 6 次' },
  { name: '项目验收单.docx', fields: '9 个字段', format: 'Word', updated: '12 月 01 日', used: '本周 3 次' },
]

const activityItems = [
  { title: '林晓 上传了新文档', description: '华东区域采购合同_2026.pdf', time: '10:24' },
  { title: '周宁 完成了任务', description: '年度服务协议信息整理', time: '10:02' },
  { title: '发现 2 封新邮件', description: '采购管理部共享邮箱', time: '09:48' },
  { title: '陈默 开始处理任务', description: '项目验收报告版本核对', time: '09:21' },
]

const statusColor: Record<TaskStatus, string> = {
  处理中: 'orange',
  待分配: 'gold',
  已完成: 'green',
  失败: 'red',
}

const viewTitles: Record<ViewKey, string> = {
  overview: '工作台',
  documents: '文档库',
  emails: '邮件接入',
  tasks: '处理任务',
  templates: '模板管理',
}

function App() {
  const [messageApi, contextHolder] = message.useMessage()
  const [loggedIn, setLoggedIn] = useState(false)
  const [username, setUsername] = useState('')
  const [activeView, setActiveView] = useState<ViewKey>('overview')
  const [tasks, setTasks] = useState(tasksSeed)
  const [taskStatus, setTaskStatus] = useState('全部')
  const [searchText, setSearchText] = useState('')
  const [createOpen, setCreateOpen] = useState(false)
  const [form] = Form.useForm<TaskFormValues>()

  const filteredTasks = tasks.filter((task) => {
    const matchesStatus = taskStatus === '全部' || task.status === taskStatus
    const matchesSearch = `${task.name} ${task.id} ${task.owner}`.toLowerCase().includes(searchText.toLowerCase())
    return matchesStatus && matchesSearch
  })

  const notifyMock = (action: string) => messageApi.info(`${action}为演示功能，尚未连接后端`)

  const onLogin = (values: LoginValues) => {
    const account = values.account.trim()
    setUsername(account.includes('@') ? account.split('@')[0] : account)
    setLoggedIn(true)
  }

  const onCreateTask = (values: TaskFormValues) => {
    const newTask: Task = {
      id: `TK-${2409 + tasks.length - tasksSeed.length}`,
      name: values.taskName.trim(),
      type: values.taskType,
      status: '待分配',
      progress: 0,
      owner: '未分配',
      updatedAt: '刚刚',
      files: 1,
    }
    setTasks((current) => [newTask, ...current])
    setActiveView('tasks')
    setTaskStatus('全部')
    setCreateOpen(false)
    form.resetFields()
    messageApi.success('任务已添加到演示列表')
  }

  const taskColumns: TableColumnsType<Task> = [
    {
      title: '任务名称',
      dataIndex: 'name',
      render: (name: string, task) => <Space direction="vertical" size={0}><Text strong>{name}</Text><Text type="secondary">{task.id}</Text></Space>,
    },
    { title: '任务类型', dataIndex: 'type' },
    {
      title: '状态 / 进度',
      dataIndex: 'status',
      render: (status: TaskStatus, task) => <Space direction="vertical" size={4}><Tag color={statusColor[status]}>{status}</Tag>{status === '处理中' && <Progress percent={task.progress} size="small" showInfo={false} />}</Space>,
    },
    { title: '处理人', dataIndex: 'owner', render: (owner: string) => <Space><Avatar size="small" icon={owner === '未分配' ? <UserOutlined /> : undefined}>{owner === '未分配' ? undefined : owner.slice(0, 1)}</Avatar>{owner}</Space> },
    { title: '文件数', dataIndex: 'files', render: (files: number) => `${files} 份` },
    { title: '最近更新', dataIndex: 'updatedAt' },
    { title: '操作', key: 'action', render: () => <Button type="link" onClick={() => notifyMock('查看任务')}>查看</Button> },
  ]

  const documentColumns: TableColumnsType<DocumentRecord> = [
    { title: '文件名称', dataIndex: 'name', render: (name: string) => <Space><FileTextOutlined />{name}</Space> },
    { title: '分类', dataIndex: 'category' },
    { title: '当前版本', dataIndex: 'version' },
    { title: '解析状态', dataIndex: 'status', render: (status: string) => <Tag color={status === '已解析' ? 'green' : 'processing'}>{status}</Tag> },
    { title: '上传时间', dataIndex: 'time' },
    { title: '上传者', dataIndex: 'owner' },
  ]

  const emailColumns: TableColumnsType<EmailRecord> = [
    { title: '邮件主题', dataIndex: 'subject', render: (subject: string) => <Space><MailOutlined />{subject}</Space> },
    { title: '发件人', dataIndex: 'sender' },
    { title: '附件', dataIndex: 'attachments' },
    { title: '状态', dataIndex: 'status', render: (status: string) => <Tag color={status === '已导入' ? 'green' : 'orange'}>{status}</Tag> },
    { title: '接收时间', dataIndex: 'time' },
    { title: '操作', key: 'action', render: () => <Button type="link" onClick={() => notifyMock('查看邮件')}>查看</Button> },
  ]

  const templateColumns: TableColumnsType<TemplateRecord> = [
    { title: '模板名称', dataIndex: 'name', render: (name: string) => <Space><FileDoneOutlined />{name}</Space> },
    { title: '字段数', dataIndex: 'fields' },
    { title: '格式', dataIndex: 'format' },
    { title: '最近更新', dataIndex: 'updated' },
    { title: '本周使用', dataIndex: 'used' },
    { title: '操作', key: 'action', render: () => <Button type="link" onClick={() => notifyMock('编辑模板')}>编辑</Button> },
  ]

  const menuItems: MenuProps['items'] = [
    { key: 'account', icon: <UserOutlined />, label: '个人信息' },
    { key: 'settings', icon: <SettingOutlined />, label: '账号设置' },
    { type: 'divider' },
    { key: 'logout', icon: <LogoutOutlined />, label: '退出登录' },
  ]

  const tableForView = () => {
    if (activeView === 'documents') {
      const rows = documents.filter((item) => `${item.name} ${item.category} ${item.owner}`.toLowerCase().includes(searchText.toLowerCase()))
      return <Table<DocumentRecord> rowKey="name" columns={documentColumns} dataSource={rows} locale={{ emptyText: <Empty description="暂无匹配文档" /> }} />
    }
    if (activeView === 'emails') {
      const rows = emails.filter((item) => `${item.subject} ${item.sender}`.toLowerCase().includes(searchText.toLowerCase()))
      return <Table<EmailRecord> rowKey="subject" columns={emailColumns} dataSource={rows} locale={{ emptyText: <Empty description="暂无匹配邮件" /> }} />
    }
    const rows = templates.filter((item) => `${item.name} ${item.format}`.toLowerCase().includes(searchText.toLowerCase()))
    return <Table<TemplateRecord> rowKey="name" columns={templateColumns} dataSource={rows} locale={{ emptyText: <Empty description="暂无匹配模板" /> }} />
  }

  const actionLabel = activeView === 'documents' ? '上传文档' : activeView === 'emails' ? '发现新邮件' : activeView === 'templates' ? '上传模板' : '新建任务'

  return (
    <ConfigProvider theme={{ token: { colorPrimary: '#fa8c16', colorInfo: '#fa8c16', borderRadius: 6 } }}>
      {contextHolder}
      {!loggedIn ? (
        <main className="login-shell">
          <Card className="login-card">
            <Space direction="vertical" size={24} className="login-card-content">
              <div>
                <Space align="center"><Avatar shape="square" size={40} icon={<FileTextOutlined />} /><Title level={4} className="login-brand-title">文枢工作台</Title></Space>
                <Text type="secondary" className="login-subtitle">登录以访问部门文档工作空间</Text>
              </div>
              <Form layout="vertical" onFinish={onLogin} requiredMark={false}>
                <Form.Item label="账号" name="account" rules={[{ required: true, message: '请输入账号' }]}>
                  <Input size="large" prefix={<UserOutlined />} placeholder="邮箱或用户名" autoComplete="username" />
                </Form.Item>
                <Form.Item label="密码" name="password" rules={[{ required: true, message: '请输入密码' }]}>
                  <Input.Password size="large" prefix={<LockOutlined />} placeholder="请输入密码" autoComplete="current-password" />
                </Form.Item>
                <Button type="primary" htmlType="submit" size="large" block>登录</Button>
              </Form>
              <Text type="secondary" className="login-note">原型登录：输入任意非空账号和密码即可进入</Text>
            </Space>
          </Card>
        </main>
      ) : (
        <Layout className="app-layout">
          <Sider breakpoint="lg" collapsedWidth={64} theme="light" className="app-sider">
            <div className="sider-brand"><Avatar shape="square" icon={<FileTextOutlined />} /><Text strong>文枢工作台</Text></div>
            <Text className="department-label" type="secondary">采购管理部</Text>
            <Menu
              mode="inline"
              selectedKeys={[activeView]}
              items={navItems}
              onClick={({ key }) => { setActiveView(key as ViewKey); setSearchText('') }}
            />
            <div className="sider-bottom"><Button type="text" icon={<SettingOutlined />} onClick={() => notifyMock('系统设置')}>系统设置</Button></div>
          </Sider>
          <Layout>
            <Header className="app-header">
              <Breadcrumb items={[{ title: '工作空间' }, { title: viewTitles[activeView] }]} />
              <Space size="middle">
                <Input allowClear prefix={<SearchOutlined />} placeholder="搜索文档或任务" value={searchText} onChange={(event) => setSearchText(event.target.value)} className="header-search" />
                <Button type="text" aria-label="通知" icon={<Badge dot><BellOutlined /></Badge>} onClick={() => messageApi.info('暂无新通知')} />
                <Dropdown
                  menu={{ items: menuItems, onClick: ({ key }) => {
                    if (key === 'logout') {
                      setLoggedIn(false)
                      setUsername('')
                      setActiveView('overview')
                    } else notifyMock('个人设置')
                  } }}
                  trigger={['click']}
                >
                  <Button type="text"><Space><Avatar size="small">{username.slice(0, 1).toUpperCase()}</Avatar>{username}</Space></Button>
                </Dropdown>
              </Space>
            </Header>
            <Content className="app-content">
              <Space direction="vertical" size="large" className="content-stack">
                <div className="page-heading">
                  <div><Title level={3}>{activeView === 'overview' ? `早上好，${username}` : viewTitles[activeView]}</Title><Text type="secondary">{activeView === 'overview' ? '部门文档处理进度与待办事项概览' : '集中查看和管理部门文档处理工作'}</Text></div>
                  <Button type="primary" icon={activeView === 'emails' ? <MailOutlined /> : activeView === 'documents' || activeView === 'templates' ? <CloudUploadOutlined /> : <PlusOutlined />} onClick={() => activeView === 'overview' || activeView === 'tasks' ? setCreateOpen(true) : notifyMock(actionLabel)}>{actionLabel}</Button>
                </div>

                {activeView === 'overview' && <>
                  <Row gutter={[16, 16]}>
                    <Col xs={12} xl={6}><Card><Statistic title="待处理任务" value={8} suffix="项" prefix={<ClockCircleOutlined />} /></Card></Col>
                    <Col xs={12} xl={6}><Card><Statistic title="本周处理文档" value={1284} suffix="份" prefix={<FileTextOutlined />} /></Card></Col>
                    <Col xs={12} xl={6}><Card><Statistic title="待复核结果" value={6} suffix="项" prefix={<CheckCircleOutlined />} /></Card></Col>
                    <Col xs={12} xl={6}><Card><Statistic title="文档解析成功率" value={98.6} precision={1} suffix="%" prefix={<FileSearchOutlined />} /></Card></Col>
                  </Row>
                  <Row gutter={[16, 16]}>
                    <Col xs={24} xxl={16}>
                      <Card title="最近任务" extra={<Button type="link" onClick={() => setActiveView('tasks')}>全部任务</Button>}>
                        <Segmented options={['全部', '处理中', '待分配', '已完成']} value={taskStatus} onChange={(value) => setTaskStatus(String(value))} className="status-filter" />
                        <Table<Task> rowKey="id" columns={taskColumns} dataSource={filteredTasks.slice(0, 4)} pagination={false} scroll={{ x: 760 }} size="small" locale={{ emptyText: <Empty description="暂无匹配任务" /> }} />
                      </Card>
                    </Col>
                    <Col xs={24} xxl={8}>
                      <Card title="工作动态" extra={<Button type="link" icon={<InboxOutlined />} onClick={() => setActiveView('emails')}>邮件</Button>}>
                        <List size="small" dataSource={activityItems} renderItem={(item) => <List.Item><List.Item.Meta title={item.title} description={item.description} /><Text type="secondary">{item.time}</Text></List.Item>} />
                      </Card>
                    </Col>
                  </Row>
                </>}

                {activeView === 'tasks' && <Card title={`任务列表（${filteredTasks.length}）`}>
                  <Space direction="vertical" size="middle" className="full-width">
                    <Segmented options={['全部', '处理中', '待分配', '已完成', '失败']} value={taskStatus} onChange={(value) => setTaskStatus(String(value))} />
                    <Table<Task> rowKey="id" columns={taskColumns} dataSource={filteredTasks} scroll={{ x: 850 }} locale={{ emptyText: <Empty description="没有匹配的任务" /> }} />
                  </Space>
                </Card>}

                {activeView !== 'overview' && activeView !== 'tasks' && <Card title={activeView === 'documents' ? '部门文件' : activeView === 'emails' ? '收件箱' : '可用模板'}>
                  {tableForView()}
                </Card>}
              </Space>
            </Content>
          </Layout>
        </Layout>
      )}

      <Modal
        title="新建处理任务"
        open={createOpen}
        onCancel={() => { setCreateOpen(false); form.resetFields() }}
        onOk={() => form.submit()}
        okText="创建任务"
        cancelText="取消"
      >
        <Form form={form} layout="vertical" onFinish={onCreateTask} initialValues={{ taskType: '抽取与模板填表' }}>
          <Form.Item label="任务名称" name="taskName" rules={[{ required: true, whitespace: true, message: '请输入任务名称' }]}>
            <Input maxLength={80} placeholder="例如：华东区域采购合同抽取" />
          </Form.Item>
          <Form.Item label="任务类型" name="taskType">
            <Select options={[{ value: '抽取与模板填表' }, { value: '智能文档操作' }]} />
          </Form.Item>
          <Text type="secondary">关联文件和任务提交将在接入后端后开放。</Text>
        </Form>
      </Modal>
    </ConfigProvider>
  )
}

export default App