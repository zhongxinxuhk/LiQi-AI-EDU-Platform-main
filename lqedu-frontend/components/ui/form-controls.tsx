"use client";
import { Input, Select } from "antd";
import { Children, isValidElement, useRef, useState, type ComponentProps, type ReactElement } from "react";

/** 旧表单仍以 FormData 提交；隐藏的原生字段保留 name/required 语义。新页面优先使用 Form.Item。 */
export function SelectField({ children, value, defaultValue, onChange, className, style, required, name, id, disabled, ...props }: ComponentProps<"select">) {
  const options = (Children.toArray(children).filter(isValidElement) as ReactElement<ComponentProps<"option">>[])
    .map(child => ({ value: String(child.props.value ?? ""), label: child.props.children, disabled: child.props.disabled }));
  const [local, setLocal] = useState(String(defaultValue ?? options[0]?.value ?? ""));
  const [invalid, setInvalid] = useState(false);
  const native = useRef<HTMLSelectElement>(null);
  const control = useRef<React.ComponentRef<typeof Select>>(null);
  const current = String(value ?? local);
  return <span className="platform-select-field" style={style}>
    <Select id={id} ref={control} className={className} style={{ width: "100%" }} disabled={disabled}
      aria-label={props["aria-label"]} aria-labelledby={props["aria-labelledby"]} aria-required={required}
      status={invalid ? "error" : undefined} value={current} options={options} onChange={next => {
        setLocal(next); setInvalid(false);
        if (native.current) {
          native.current.value = next;
          onChange?.({ target: native.current, currentTarget: native.current } as React.ChangeEvent<HTMLSelectElement>);
        }
      }} />
    <select {...props} ref={native} name={name} required={required} disabled={disabled} tabIndex={-1} aria-hidden="true"
      className="platform-native-field" value={current} onChange={() => {}}
      onInvalid={event => { event.preventDefault(); setInvalid(true); control.current?.focus(); }}>{children}</select>
  </span>;
}
export function TextareaField({ ref, ...props }: ComponentProps<"textarea">) {
  return <Input.TextArea {...props} ref={instance => {
    const element = instance?.resizableTextArea?.textArea ?? null;
    if (typeof ref === "function") ref(element); else if (ref) ref.current = element;
  }} />;
}
