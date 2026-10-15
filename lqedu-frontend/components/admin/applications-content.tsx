"use client";
import { useCallback, useEffect, useRef, useState } from "react";
import { Alert, Button, Card, Drawer, Empty, Form, Input, Select, Space, Table, Tag, Typography } from "antd";
import { ApplicationDetailView } from "@/components/student/application-detail";
import { APPLICATION_CATEGORIES, applicationJson, readApplicationDetail, type ApplicationDetail } from "@/lib/applications";
import { getTranslations } from "@/lib/static-translations";
const t=getTranslations("Admin.applications"), ts=getTranslations("Student.applications");
const pageSize=20;
export function AdminApplicationsContent() {
  const [items,setItems]=useState<ApplicationDetail[]>([]), [total,setTotal]=useState(0), [page,setPage]=useState(1);
  const [status,setStatus]=useState("PENDING"), [loading,setLoading]=useState(true), [busy,setBusy]=useState(false);
  const [error,setError]=useState<string|null>(null), [reviewError,setReviewError]=useState<string|null>(null), [notice,setNotice]=useState<string|null>(null);
  const [selected,setSelected]=useState<ApplicationDetail|null>(null);
  const [form]=Form.useForm();
  const sending=useRef(false), generation=useRef(0);
  const load=useCallback(async()=>{
    const version=++generation.current; setLoading(true);setError(null);
    try {
      const body=await applicationJson(await fetch(`/api/admin/applications?${new URLSearchParams({status,page:String(page),pageSize:String(pageSize)})}`,{cache:"no-store"})) as {items?:unknown;total?:unknown}|null;
      if(!body||!Array.isArray(body.items)||typeof body.total!=="number")throw new Error(ts("invalidResponse"));
      const rows=body.items.map(readApplicationDetail);
      if(version!==generation.current)return;
      if(page>1&&rows.length===0){setPage(Math.max(1,Math.ceil(body.total/pageSize)));return;}
      setItems(rows);setTotal(body.total);
    } catch(e){if(version===generation.current)setError(e instanceof Error?e.message:ts("loadFailed"));}
    finally{if(version===generation.current)setLoading(false);}
  },[page,status]);
  useEffect(()=>{const timer=setTimeout(()=>void load(),0);return()=>clearTimeout(timer);},[load]);
  const select=(item:ApplicationDetail)=>{setSelected(item);setReviewError(null);setNotice(null);form.resetFields();};
  async function review(values:{decision:string;comment:string}){
    if(!selected||sending.current)return;
    sending.current=true;setBusy(true);setReviewError(null);setNotice(null);
    try{
      const response=await fetch(`/api/admin/applications/${selected.id}/review`,{method:"POST",headers:{"Content-Type":"application/json"},body:JSON.stringify(values)});
      if(response.status===409){setSelected(null);setNotice(t("conflict"));await load();return;}
      setSelected(readApplicationDetail(await applicationJson(response)));setNotice(t("reviewed"));await load();
    }catch(e){setReviewError(e instanceof Error?e.message:ts("requestFailed"));}
    finally{sending.current=false;setBusy(false);}
  }
  return <div className="platform-page">
    <div><Typography.Title level={3}>{t("title")}</Typography.Title><Typography.Paragraph type="secondary">{ts("fulfillmentNote")}</Typography.Paragraph></div>
    {notice&&<Alert type="info" showIcon title={notice}/>}
    {error&&<Alert type="error" showIcon title={error} action={<Button onClick={()=>void load()}>{ts("retry")}</Button>}/>}
    <Card>
      <Space wrap className="mb-4"><span>{t("statusLabel")}</span><Select aria-label={t("statusLabel")} value={status} disabled={busy} style={{width:160}}
        options={[{value:"",label:ts("filter.all")},...["PENDING","APPROVED","REJECTED"].map(value=>({value,label:ts(`status.${value.toLowerCase()}`)}))]}
        onChange={value=>{setStatus(value);setPage(1);setSelected(null);setNotice(null);}}/>
        <Button loading={loading} disabled={busy} onClick={()=>void load()}>{t("refresh")}</Button></Space>
      <Table<ApplicationDetail> rowKey="id" dataSource={error?[]:items} loading={loading} scroll={{x:720}}
        locale={{emptyText:<Empty description={ts("empty")}/>}}
        pagination={{current:page,pageSize,total,showSizeChanger:false,onChange:p=>{setPage(p);setSelected(null);},disabled:busy}}
        columns={[
          {title:ts("titleLabel"),dataIndex:"title",render:(title:string,item)=><Button type="link" onClick={()=>select(item)} disabled={busy}>{title}</Button>},
          {title:t("student"),dataIndex:"studentName"},
          {title:ts("categoryLabel"),dataIndex:"category",render:(value:keyof typeof APPLICATION_CATEGORIES)=>ts(APPLICATION_CATEGORIES[value])},
          {title:t("statusLabel"),dataIndex:"status",render:(value:string)=><Tag color={value==="PENDING"?"processing":value==="APPROVED"?"success":"error"}>{ts(`status.${value.toLowerCase()}`)}</Tag>},
          {title:t("view"),key:"action",render:(_,item)=><Button disabled={busy} onClick={()=>select(item)}>{t(item.status==="PENDING"?"review":"view")}</Button>},
        ]}/>
    </Card>
    <Drawer title={selected?.title} open={!!selected} onClose={()=>!busy&&setSelected(null)} size={520} closable={!busy} maskClosable={!busy}>
      {selected&&<Space orientation="vertical" size="large" style={{width:"100%"}}>
        <Typography.Text>{t("student")}: {selected.studentName}</Typography.Text>
        <ApplicationDetailView item={selected}/>
        {selected.status==="PENDING"&&<Form form={form} layout="vertical" initialValues={{decision:"APPROVED"}} disabled={busy} onFinish={review}>
          <Form.Item label={t("decision")} name="decision" rules={[{required:true}]}><Select options={["APPROVED","REJECTED"].map(value=>({value,label:ts(`status.${value.toLowerCase()}`)}))}/></Form.Item>
          <Form.Item label={ts("reviewComment")} name="comment" rules={[{required:true,whitespace:true,max:2000}]}><Input.TextArea rows={4} maxLength={2000} showCount/></Form.Item>
          <Typography.Paragraph type="secondary">{t("finalDecision")}</Typography.Paragraph>
          {reviewError&&<Alert type="error" showIcon title={reviewError} className="mb-4"/>}
          <Button type="primary" htmlType="submit" loading={busy}>{t(busy?"submitting":"submitReview")}</Button>
        </Form>}
      </Space>}
    </Drawer>
  </div>;
}
