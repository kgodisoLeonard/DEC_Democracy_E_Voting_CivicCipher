// Small, accessible, dependency-free components styled after the shadcn/ui design system.
// Text is always added using textContent (including values returned by the backend).
export function el(tag, attrs = {}, ...children) {
  const node = document.createElement(tag);
  for (const [name,value] of Object.entries(attrs)) {
    if (value === undefined || value === null || value === false) continue;
    if (name === "className") node.className = value;
    else if (name === "text") node.textContent = value;
    else if (name.startsWith("on") && typeof value === "function") node.addEventListener(name.slice(2).toLowerCase(),value);
    else if (value === true) node.setAttribute(name,"");
    else node.setAttribute(name,String(value));
  }
  for (const child of children.flat(Infinity)) {
    if (child === undefined || child === null || child === false) continue;
    node.append(child instanceof Node ? child : document.createTextNode(String(child)));
  }
  return node;
}
export const button = (text, attrs={}) => el("button",{type:"button",className:"button",...attrs},text);
export const field = (label,input,hint) => el("div",{className:"field"},
  el("label",{for:input.id},label),input,hint ? el("small",{className:"field-hint",id:input.id+"-hint"},hint):null);
export const heading = (title, description, extra) => el("div",{className:"page-heading"},
  el("div",{},el("h1",{},title),el("p",{},description)),extra);
export const card = (title,description,...content) => el("section",{className:"card"},
  el("div",{className:"card-header"},el("h2",{},title),description?el("p",{},description):null),...content);
export const badge = (text,variant="neutral") => el("span",{className:"badge badge-"+variant},text);
export function notice(text,variant="info") {
  return el("div",{className:"notice notice-"+variant,role:variant==="error"?"alert":"status"},text);
}
export const emptyStatus = () => el("div",{"aria-live":"polite",className:"form-feedback"});
export function replaceStatus(target,message,variant="error") { target.replaceChildren(notice(message,variant)); }
export function provinceName(provinces,code) { return provinces.find(p=>p.code===code)?.name??code; }
export const formatNumber = value => new Intl.NumberFormat("en-ZA").format(value);
export const formatPercent = value => new Intl.NumberFormat("en-ZA",{maximumFractionDigits:1}).format(value)+"%";
export const isVoterId = value => /^[0-9]{13}$/.test(value);
export const isAnalystId = value => /^[0-9]{8}$/.test(value);
