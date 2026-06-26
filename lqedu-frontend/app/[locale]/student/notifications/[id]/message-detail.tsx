"use client";

import { useParams } from "next/navigation";
import Link from "next/link";
import {
  ArrowLeft,
  Bell,
  Clock,
  Tag,
  User,
} from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Separator } from "@/components/ui/separator";
import { Card, CardContent } from "@/components/ui/card";
import { cn } from "@/lib/utils";

/* -- Category badge style -- */
const CATEGORY_BADGE_STYLE: Record<string, string> = {
  finance: "bg-emerald-500 text-white",
  course: "bg-blue-500 text-white",
  security: "bg-rose-500 text-white",
  exception: "bg-amber-500 text-white",
  activity: "bg-purple-500 text-white",
  service: "bg-cyan-500 text-white",
};

/* -- Message detail data -- */
interface MessageDetail {
  id: string;
  title: string;
  time: string;
  category: string;
  categoryLabel: string;
  sender: string;
  content: React.ReactNode;
}

const MESSAGE_DETAILS: Record<string, MessageDetail> = {
  "1": {
    id: "1",
    title: "GPU 资源计费扣款通知",
    time: "2026-06-27 09:15:00",
    category: "finance",
    categoryLabel: "账户资金消息",
    sender: "系统计费中心",
    content: (
      <div className="space-y-4">
        <p>尊敬的用户：张明远</p>
        <p>您的 GPU 资源使用已产生费用扣款，详情如下：</p>
        <div className="overflow-x-auto">
          <table className="w-full border-collapse text-sm">
            <thead>
              <tr className="border-b bg-muted/50">
                <th className="px-4 py-2.5 text-left font-medium">资源类型</th>
                <th className="px-4 py-2.5 text-left font-medium">使用时长</th>
                <th className="px-4 py-2.5 text-left font-medium">单价</th>
                <th className="px-4 py-2.5 text-left font-medium">扣款金额</th>
              </tr>
            </thead>
            <tbody>
              <tr className="border-b">
                <td className="px-4 py-2.5">NVIDIA A100 80GB</td>
                <td className="px-4 py-2.5">4.5 小时</td>
                <td className="px-4 py-2.5">¥32.00/小时</td>
                <td className="px-4 py-2.5 font-medium">¥144.00</td>
              </tr>
              <tr className="border-b">
                <td className="px-4 py-2.5">存储空间 (50GB)</td>
                <td className="px-4 py-2.5">30 天</td>
                <td className="px-4 py-2.5">¥0.50/天</td>
                <td className="px-4 py-2.5 font-medium">¥15.00</td>
              </tr>
            </tbody>
          </table>
        </div>
        <p>本次扣款合计：<span className="font-semibold text-primary">¥159.00</span></p>
        <p className="text-muted-foreground">如对账单有疑问，请联系平台管理员。</p>
      </div>
    ),
  },
  "2": {
    id: "2",
    title: "深度学习课程新增实验任务",
    time: "2026-06-27 08:45:00",
    category: "course",
    categoryLabel: "课程消息",
    sender: "深度学习课程组",
    content: (
      <div className="space-y-4">
        <p>尊敬的同学：张明远</p>
        <p>深度学习课程已发布新的实验任务，请及时查看并完成。</p>
        <div className="overflow-x-auto">
          <table className="w-full border-collapse text-sm">
            <thead>
              <tr className="border-b bg-muted/50">
                <th className="px-4 py-2.5 text-left font-medium">项目</th>
                <th className="px-4 py-2.5 text-left font-medium">详情</th>
              </tr>
            </thead>
            <tbody>
              <tr className="border-b">
                <td className="px-4 py-2.5 font-medium">实验名称</td>
                <td className="px-4 py-2.5">CNN 图像分类实战</td>
              </tr>
              <tr className="border-b">
                <td className="px-4 py-2.5 font-medium">截止时间</td>
                <td className="px-4 py-2.5">2026-07-04 23:59:59</td>
              </tr>
              <tr className="border-b">
                <td className="px-4 py-2.5 font-medium">提交方式</td>
                <td className="px-4 py-2.5">在线提交 Jupyter Notebook</td>
              </tr>
              <tr className="border-b">
                <td className="px-4 py-2.5 font-medium">分值</td>
                <td className="px-4 py-2.5">100 分</td>
              </tr>
            </tbody>
          </table>
        </div>
        <p>请登录实验平台查看详情并开始实验。</p>
      </div>
    ),
  },
  "3": {
    id: "3",
    title: "账号异地登录安全提醒",
    time: "2026-06-27 08:15:00",
    category: "security",
    categoryLabel: "安全消息",
    sender: "安全中心",
    content: (
      <div className="space-y-4">
        <p>尊敬的用户：张明远</p>
        <p>系统检测到您的账号在异地登录，详情如下：</p>
        <div className="overflow-x-auto">
          <table className="w-full border-collapse text-sm">
            <thead>
              <tr className="border-b bg-muted/50">
                <th className="px-4 py-2.5 text-left font-medium">项目</th>
                <th className="px-4 py-2.5 text-left font-medium">详情</th>
              </tr>
            </thead>
            <tbody>
              <tr className="border-b">
                <td className="px-4 py-2.5 font-medium">登录时间</td>
                <td className="px-4 py-2.5">2026-06-27 08:12:33</td>
              </tr>
              <tr className="border-b">
                <td className="px-4 py-2.5 font-medium">登录 IP</td>
                <td className="px-4 py-2.5">120.231.45.67</td>
              </tr>
              <tr className="border-b">
                <td className="px-4 py-2.5 font-medium">登录地点</td>
                <td className="px-4 py-2.5">广东省深圳市</td>
              </tr>
              <tr className="border-b">
                <td className="px-4 py-2.5 font-medium">设备信息</td>
                <td className="px-4 py-2.5">Chrome 120 / Windows 11</td>
              </tr>
            </tbody>
          </table>
        </div>
        <p className="text-amber-600 font-medium">如非本人操作，请立即修改密码并联系管理员。</p>
      </div>
    ),
  },
  "4": {
    id: "4",
    title: "实验环境 JupyterLab 连接超时",
    time: "2026-06-27 07:15:00",
    category: "exception",
    categoryLabel: "异常通知",
    sender: "实验平台监控",
    content: (
      <div className="space-y-4">
        <p>尊敬的用户：张明远</p>
        <p>您的实验环境 JupyterLab 实例出现连接超时，可能原因及处理建议如下：</p>
        <div className="overflow-x-auto">
          <table className="w-full border-collapse text-sm">
            <thead>
              <tr className="border-b bg-muted/50">
                <th className="px-4 py-2.5 text-left font-medium">项目</th>
                <th className="px-4 py-2.5 text-left font-medium">详情</th>
              </tr>
            </thead>
            <tbody>
              <tr className="border-b">
                <td className="px-4 py-2.5 font-medium">实例 ID</td>
                <td className="px-4 py-2.5">jupyter-20260627-001</td>
              </tr>
              <tr className="border-b">
                <td className="px-4 py-2.5 font-medium">超时时间</td>
                <td className="px-4 py-2.5">2026-06-27 07:14:58</td>
              </tr>
              <tr className="border-b">
                <td className="px-4 py-2.5 font-medium">可能原因</td>
                <td className="px-4 py-2.5">GPU 资源不足 / 网络波动</td>
              </tr>
            </tbody>
          </table>
        </div>
        <p>建议您重新启动实验环境，如问题持续存在请联系技术支持。</p>
      </div>
    ),
  },
  "5": {
    id: "5",
    title: "Python 机器学习作业截止提醒",
    time: "2026-06-27 06:15:00",
    category: "course",
    categoryLabel: "课程消息",
    sender: "Python 机器学习课程组",
    content: (
      <div className="space-y-4">
        <p>尊敬的同学：张明远</p>
        <p>以下作业即将到期，请尽快完成提交：</p>
        <div className="overflow-x-auto">
          <table className="w-full border-collapse text-sm">
            <thead>
              <tr className="border-b bg-muted/50">
                <th className="px-4 py-2.5 text-left font-medium">项目</th>
                <th className="px-4 py-2.5 text-left font-medium">详情</th>
              </tr>
            </thead>
            <tbody>
              <tr className="border-b">
                <td className="px-4 py-2.5 font-medium">作业名称</td>
                <td className="px-4 py-2.5">逻辑回归与决策树对比实验</td>
              </tr>
              <tr className="border-b">
                <td className="px-4 py-2.5 font-medium">截止时间</td>
                <td className="px-4 py-2.5 text-red-500 font-medium">2026-06-27 23:59:59</td>
              </tr>
              <tr className="border-b">
                <td className="px-4 py-2.5 font-medium">当前状态</td>
                <td className="px-4 py-2.5 text-amber-500">未提交</td>
              </tr>
            </tbody>
          </table>
        </div>
        <p>逾期提交将扣除 20% 的分数，请合理安排时间。</p>
      </div>
    ),
  },
  "6": {
    id: "6",
    title: "AI 算法竞赛报名开始",
    time: "2026-06-26 16:15:00",
    category: "activity",
    categoryLabel: "活动消息",
    sender: "竞赛组委会",
    content: (
      <div className="space-y-4">
        <p>尊敬的同学：张明远</p>
        <p>2026 年度 AI 算法竞赛现已开放报名，欢迎积极参与！</p>
        <div className="overflow-x-auto">
          <table className="w-full border-collapse text-sm">
            <thead>
              <tr className="border-b bg-muted/50">
                <th className="px-4 py-2.5 text-left font-medium">项目</th>
                <th className="px-4 py-2.5 text-left font-medium">详情</th>
              </tr>
            </thead>
            <tbody>
              <tr className="border-b">
                <td className="px-4 py-2.5 font-medium">竞赛名称</td>
                <td className="px-4 py-2.5">2026 全国高校 AI 算法挑战赛</td>
              </tr>
              <tr className="border-b">
                <td className="px-4 py-2.5 font-medium">报名截止</td>
                <td className="px-4 py-2.5">2026-07-15 23:59:59</td>
              </tr>
              <tr className="border-b">
                <td className="px-4 py-2.5 font-medium">赛题方向</td>
                <td className="px-4 py-2.5">自然语言处理 / 计算机视觉 / 推荐系统</td>
              </tr>
              <tr className="border-b">
                <td className="px-4 py-2.5 font-medium">奖金池</td>
                <td className="px-4 py-2.5 font-medium text-primary">¥50,000</td>
              </tr>
            </tbody>
          </table>
        </div>
        <p>请登录竞赛平台查看详情并组队报名。</p>
      </div>
    ),
  },
  "7": {
    id: "7",
    title: "平台维护通知：本周六 22:00-02:00",
    time: "2026-06-26 10:00:00",
    category: "service",
    categoryLabel: "服务消息",
    sender: "运维团队",
    content: (
      <div className="space-y-4">
        <p>尊敬的用户：张明远</p>
        <p>平台将于本周六进行系统维护升级，届时服务将暂时不可用。</p>
        <div className="overflow-x-auto">
          <table className="w-full border-collapse text-sm">
            <thead>
              <tr className="border-b bg-muted/50">
                <th className="px-4 py-2.5 text-left font-medium">项目</th>
                <th className="px-4 py-2.5 text-left font-medium">详情</th>
              </tr>
            </thead>
            <tbody>
              <tr className="border-b">
                <td className="px-4 py-2.5 font-medium">维护时间</td>
                <td className="px-4 py-2.5">2026-06-28 22:00 - 2026-06-29 02:00</td>
              </tr>
              <tr className="border-b">
                <td className="px-4 py-2.5 font-medium">影响范围</td>
                <td className="px-4 py-2.5">全部平台服务</td>
              </tr>
              <tr className="border-b">
                <td className="px-4 py-2.5 font-medium">维护内容</td>
                <td className="px-4 py-2.5">数据库升级、性能优化</td>
              </tr>
            </tbody>
          </table>
        </div>
        <p>请提前保存实验数据，维护期间如有紧急问题请联系值班管理员。</p>
      </div>
    ),
  },
  "8": {
    id: "8",
    title: "本月资源使用账单已生成",
    time: "2026-06-26 08:00:00",
    category: "finance",
    categoryLabel: "账户资金消息",
    sender: "系统计费中心",
    content: (
      <div className="space-y-4">
        <p>尊敬的用户：张明远</p>
        <p>2026 年 6 月资源使用账单已生成，详情如下：</p>
        <div className="overflow-x-auto">
          <table className="w-full border-collapse text-sm">
            <thead>
              <tr className="border-b bg-muted/50">
                <th className="px-4 py-2.5 text-left font-medium">费用项目</th>
                <th className="px-4 py-2.5 text-left font-medium">金额</th>
              </tr>
            </thead>
            <tbody>
              <tr className="border-b">
                <td className="px-4 py-2.5">GPU 计算资源</td>
                <td className="px-4 py-2.5">¥856.00</td>
              </tr>
              <tr className="border-b">
                <td className="px-4 py-2.5">存储空间</td>
                <td className="px-4 py-2.5">¥45.00</td>
              </tr>
              <tr className="border-b">
                <td className="px-4 py-2.5">网络流量</td>
                <td className="px-4 py-2.5">¥12.30</td>
              </tr>
              <tr className="border-b bg-muted/30">
                <td className="px-4 py-2.5 font-medium">合计</td>
                <td className="px-4 py-2.5 font-bold text-primary">¥913.30</td>
              </tr>
            </tbody>
          </table>
        </div>
        <p>账单将于下月 5 日自动从账户余额中扣除，请确保余额充足。</p>
      </div>
    ),
  },
  "9": {
    id: "9",
    title: "计算机视觉期中成绩已发布",
    time: "2026-06-25 14:00:00",
    category: "course",
    categoryLabel: "课程消息",
    sender: "计算机视觉课程组",
    content: (
      <div className="space-y-4">
        <p>尊敬的同学：张明远</p>
        <p>计算机视觉课程期中考试成绩已发布，您的成绩如下：</p>
        <div className="overflow-x-auto">
          <table className="w-full border-collapse text-sm">
            <thead>
              <tr className="border-b bg-muted/50">
                <th className="px-4 py-2.5 text-left font-medium">项目</th>
                <th className="px-4 py-2.5 text-left font-medium">详情</th>
              </tr>
            </thead>
            <tbody>
              <tr className="border-b">
                <td className="px-4 py-2.5 font-medium">考试名称</td>
                <td className="px-4 py-2.5">计算机视觉期中考试</td>
              </tr>
              <tr className="border-b">
                <td className="px-4 py-2.5 font-medium">得分</td>
                <td className="px-4 py-2.5 text-primary font-bold">87 / 100</td>
              </tr>
              <tr className="border-b">
                <td className="px-4 py-2.5 font-medium">班级排名</td>
                <td className="px-4 py-2.5">第 8 名 / 共 45 人</td>
              </tr>
              <tr className="border-b">
                <td className="px-4 py-2.5 font-medium">等级</td>
                <td className="px-4 py-2.5">良好</td>
              </tr>
            </tbody>
          </table>
        </div>
        <p>如有疑问可在一周内申请成绩复核。</p>
      </div>
    ),
  },
  "10": {
    id: "10",
    title: "密码修改成功通知",
    time: "2026-06-24 20:30:00",
    category: "security",
    categoryLabel: "安全消息",
    sender: "安全中心",
    content: (
      <div className="space-y-4">
        <p>尊敬的用户：张明远</p>
        <p>您的账号密码已成功修改。</p>
        <div className="overflow-x-auto">
          <table className="w-full border-collapse text-sm">
            <thead>
              <tr className="border-b bg-muted/50">
                <th className="px-4 py-2.5 text-left font-medium">项目</th>
                <th className="px-4 py-2.5 text-left font-medium">详情</th>
              </tr>
            </thead>
            <tbody>
              <tr className="border-b">
                <td className="px-4 py-2.5 font-medium">修改时间</td>
                <td className="px-4 py-2.5">2026-06-24 20:28:45</td>
              </tr>
              <tr className="border-b">
                <td className="px-4 py-2.5 font-medium">操作 IP</td>
                <td className="px-4 py-2.5">43.138.241.202</td>
              </tr>
            </tbody>
          </table>
        </div>
        <p className="text-amber-600">如非本人操作，请立即联系管理员锁定账号。</p>
      </div>
    ),
  },
  "11": {
    id: "11",
    title: "GPU 显存不足任务自动终止",
    time: "2026-06-24 15:20:00",
    category: "exception",
    categoryLabel: "异常通知",
    sender: "实验平台监控",
    content: (
      <div className="space-y-4">
        <p>尊敬的用户：张明远</p>
        <p>由于 GPU 显存不足，您的训练任务已被系统自动终止。</p>
        <div className="overflow-x-auto">
          <table className="w-full border-collapse text-sm">
            <thead>
              <tr className="border-b bg-muted/50">
                <th className="px-4 py-2.5 text-left font-medium">项目</th>
                <th className="px-4 py-2.5 text-left font-medium">详情</th>
              </tr>
            </thead>
            <tbody>
              <tr className="border-b">
                <td className="px-4 py-2.5 font-medium">任务 ID</td>
                <td className="px-4 py-2.5">task-20260624-003</td>
              </tr>
              <tr className="border-b">
                <td className="px-4 py-2.5 font-medium">任务名称</td>
                <td className="px-4 py-2.5">YOLOv8 目标检测训练</td>
              </tr>
              <tr className="border-b">
                <td className="px-4 py-2.5 font-medium">显存需求</td>
                <td className="px-4 py-2.5">24GB</td>
              </tr>
              <tr className="border-b">
                <td className="px-4 py-2.5 font-medium">可用显存</td>
                <td className="px-4 py-2.5 text-red-500">16GB</td>
              </tr>
            </tbody>
          </table>
        </div>
        <p>建议减小 batch size 或选择更大显存的 GPU 资源后重新提交。</p>
      </div>
    ),
  },
  "12": {
    id: "12",
    title: "实验环境续期申请已通过",
    time: "2026-06-23 11:00:00",
    category: "service",
    categoryLabel: "服务消息",
    sender: "资源管理中心",
    content: (
      <div className="space-y-4">
        <p>尊敬的用户：张明远</p>
        <p>您提交的实验环境续期申请已审批通过，详情如下：</p>
        <div className="overflow-x-auto">
          <table className="w-full border-collapse text-sm">
            <thead>
              <tr className="border-b bg-muted/50">
                <th className="px-4 py-2.5 text-left font-medium">项目</th>
                <th className="px-4 py-2.5 text-left font-medium">详情</th>
              </tr>
            </thead>
            <tbody>
              <tr className="border-b">
                <td className="px-4 py-2.5 font-medium">申请编号</td>
                <td className="px-4 py-2.5">REQ-20260622-015</td>
              </tr>
              <tr className="border-b">
                <td className="px-4 py-2.5 font-medium">续期时长</td>
                <td className="px-4 py-2.5">30 天</td>
              </tr>
              <tr className="border-b">
                <td className="px-4 py-2.5 font-medium">新到期日</td>
                <td className="px-4 py-2.5">2026-07-23</td>
              </tr>
              <tr className="border-b">
                <td className="px-4 py-2.5 font-medium">审批人</td>
                <td className="px-4 py-2.5">李教授</td>
              </tr>
            </tbody>
          </table>
        </div>
        <p>您的实验环境已自动续期，请继续使用。</p>
      </div>
    ),
  },
  "13": {
    id: "13",
    title: "大模型技术分享会邀请函",
    time: "2026-06-22 09:00:00",
    category: "activity",
    categoryLabel: "活动消息",
    sender: "学术交流中心",
    content: (
      <div className="space-y-4">
        <p>尊敬的同学：张明远</p>
        <p>诚挚邀请您参加大模型技术分享会，详情如下：</p>
        <div className="overflow-x-auto">
          <table className="w-full border-collapse text-sm">
            <thead>
              <tr className="border-b bg-muted/50">
                <th className="px-4 py-2.5 text-left font-medium">项目</th>
                <th className="px-4 py-2.5 text-left font-medium">详情</th>
              </tr>
            </thead>
            <tbody>
              <tr className="border-b">
                <td className="px-4 py-2.5 font-medium">活动名称</td>
                <td className="px-4 py-2.5">大模型技术前沿分享会</td>
              </tr>
              <tr className="border-b">
                <td className="px-4 py-2.5 font-medium">时间</td>
                <td className="px-4 py-2.5">2026-06-28 14:00 - 17:00</td>
              </tr>
              <tr className="border-b">
                <td className="px-4 py-2.5 font-medium">地点</td>
                <td className="px-4 py-2.5">图书馆报告厅 A301</td>
              </tr>
              <tr className="border-b">
                <td className="px-4 py-2.5 font-medium">主讲嘉宾</td>
                <td className="px-4 py-2.5">张教授（中科院计算所）</td>
              </tr>
            </tbody>
          </table>
        </div>
        <p>名额有限，请尽早报名。</p>
      </div>
    ),
  },
  "14": {
    id: "14",
    title: "自然语言处理课程更新",
    time: "2026-06-22 08:30:00",
    category: "course",
    categoryLabel: "课程消息",
    sender: "自然语言处理课程组",
    content: (
      <div className="space-y-4">
        <p>尊敬的同学：张明远</p>
        <p>自然语言处理课程内容已更新，新增以下章节：</p>
        <div className="overflow-x-auto">
          <table className="w-full border-collapse text-sm">
            <thead>
              <tr className="border-b bg-muted/50">
                <th className="px-4 py-2.5 text-left font-medium">章节</th>
                <th className="px-4 py-2.5 text-left font-medium">内容</th>
                <th className="px-4 py-2.5 text-left font-medium">状态</th>
              </tr>
            </thead>
            <tbody>
              <tr className="border-b">
                <td className="px-4 py-2.5">第 8 章</td>
                <td className="px-4 py-2.5">Transformer 架构详解</td>
                <td className="px-4 py-2.5 text-green-500">已发布</td>
              </tr>
              <tr className="border-b">
                <td className="px-4 py-2.5">第 9 章</td>
                <td className="px-4 py-2.5">BERT 与 GPT 预训练模型</td>
                <td className="px-4 py-2.5 text-green-500">已发布</td>
              </tr>
              <tr className="border-b">
                <td className="px-4 py-2.5">第 10 章</td>
                <td className="px-4 py-2.5">大语言模型应用实践</td>
                <td className="px-4 py-2.5 text-amber-500">即将发布</td>
              </tr>
            </tbody>
          </table>
        </div>
        <p>请及时登录学习平台查看更新内容。</p>
      </div>
    ),
  },
  "15": {
    id: "15",
    title: "存储空间扩容费用确认",
    time: "2026-06-21 16:45:00",
    category: "finance",
    categoryLabel: "账户资金消息",
    sender: "系统计费中心",
    content: (
      <div className="space-y-4">
        <p>尊敬的用户：张明远</p>
        <p>您申请的存储空间扩容已完成，费用详情如下：</p>
        <div className="overflow-x-auto">
          <table className="w-full border-collapse text-sm">
            <thead>
              <tr className="border-b bg-muted/50">
                <th className="px-4 py-2.5 text-left font-medium">项目</th>
                <th className="px-4 py-2.5 text-left font-medium">详情</th>
              </tr>
            </thead>
            <tbody>
              <tr className="border-b">
                <td className="px-4 py-2.5 font-medium">扩容前容量</td>
                <td className="px-4 py-2.5">50GB</td>
              </tr>
              <tr className="border-b">
                <td className="px-4 py-2.5 font-medium">扩容后容量</td>
                <td className="px-4 py-2.5">100GB</td>
              </tr>
              <tr className="border-b">
                <td className="px-4 py-2.5 font-medium">月费用</td>
                <td className="px-4 py-2.5">¥50.00/月</td>
              </tr>
              <tr className="border-b">
                <td className="px-4 py-2.5 font-medium">生效时间</td>
                <td className="px-4 py-2.5">2026-06-21 16:40:00</td>
              </tr>
            </tbody>
          </table>
        </div>
        <p>新费用将在下月账单中体现。</p>
      </div>
    ),
  },
};

/* -- Fallback for unknown IDs -- */
function getDetail(id: string): MessageDetail {
  if (MESSAGE_DETAILS[id]) return MESSAGE_DETAILS[id];
  return {
    id,
    title: "消息详情",
    time: "未知",
    category: "service",
    categoryLabel: "服务消息",
    sender: "系统",
    content: <p>暂无详细内容</p>,
  };
}

export function MessageDetailContent() {
  const params = useParams();
  const id = (params?.id as string) ?? "1";
  const detail = getDetail(id);

  return (
    <div className="space-y-6">
      {/* -- Back button -- */}
      <Link href="/student/notifications">
        <Button variant="ghost" size="sm" className="gap-1.5 text-muted-foreground hover:text-foreground">
          <ArrowLeft className="size-4" />
          返回消息列表
        </Button>
      </Link>

      {/* -- Message detail card -- */}
      <Card>
        <CardContent className="p-6">
          {/* -- Header -- */}
          <div className="space-y-3">
            <h1 className="text-xl font-bold leading-tight">{detail.title}</h1>
            <div className="flex flex-wrap items-center gap-4 text-sm text-muted-foreground">
              <span className="flex items-center gap-1.5">
                <Clock className="size-3.5" />
                {detail.time}
              </span>
              <span className="flex items-center gap-1.5">
                <Tag className="size-3.5" />
                <Badge
                  className={cn(
                    "text-[10px] font-medium border-0 px-1.5 py-0",
                    CATEGORY_BADGE_STYLE[detail.category] ?? "bg-gray-500 text-white"
                  )}
                >
                  {detail.categoryLabel}
                </Badge>
              </span>
              <span className="flex items-center gap-1.5">
                <User className="size-3.5" />
                {detail.sender}
              </span>
            </div>
          </div>

          <Separator className="my-5" />

          {/* -- Body -- */}
          <div className="prose prose-sm dark:prose-invert max-w-none text-sm leading-relaxed text-foreground">
            {detail.content}
          </div>
        </CardContent>
      </Card>
    </div>
  );
}
