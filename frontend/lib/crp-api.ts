export type Page<T> = { content: T[]; page: number; size: number; totalElements: number; totalPages: number }
export type Donation = { id:number; title:string; description:string|null; category:string; status:string; donorName:string; donorEmail:string; donorPhone:string|null; unit:string; totalQuantity:number; availableQuantity:number; reservedQuantity:number; city:string; area:string; addressLine:string|null; latitude:number|null; longitude:number|null; createdAt:string; expiryDate:string|null; collectionDeadline:string }
export type Organization = { id:number; name:string; type:string; contactPerson:string; email:string; phone:string|null; city:string; area:string; addressLine:string|null; createdAt:string }
export type ResourceRequest = { id:number; reference:string; organizationId:number; organizationName:string; donationId:number; quantity:number; reservationId:number|null; status:string; failureReason:string|null; notes:string|null; createdAt:string; updatedAt:string }
export type Notification = { id:number; eventId:string; eventType:string; reservationId:number; donationId:number; recipientEmail:string; message:string; status:string; attempts:number; lastError:string|null; eventOccurredAt:string; receivedAt:string; deliveredAt:string|null }

export class ApiError extends Error {
  constructor(public status:number, message:string) { super(message); this.name = 'ApiError' }
}
const baseUrl = (process.env.NEXT_PUBLIC_API_BASE_URL || 'https://gateway-service-gmu4.onrender.com').replace(/\/$/, '')
const messages: Record<number,string> = { 400:'The backend rejected the submitted fields. Review the details and try again.', 401:'These credentials were not accepted by the API Gateway.', 404:'The requested record or endpoint could not be found.', 409:'This action conflicts with the current resource state or available stock.', 503:'A backend service is temporarily unavailable.' }
export async function api<T>(path:string, credentials:{username:string;password:string}, options:RequestInit = {}):Promise<T> {
  let response:Response
  try {
    response = await fetch(`${baseUrl}${path}`, { ...options, headers:{ Accept:'application/json', 'Content-Type':'application/json', Authorization:`Basic ${btoa(`${credentials.username}:${credentials.password}`)}`, ...options.headers } })
  } catch {
    throw new ApiError(0, `Cannot reach the API Gateway at ${baseUrl}. Confirm that it is running and that browser CORS allows this frontend origin.`)
  }
  if (!response.ok) {
    let detail = ''
    try { const body = await response.json(); detail = body.message || body.detail || body.error || '' } catch { /* backend may return an empty error body */ }
    throw new ApiError(response.status, detail || messages[response.status] || `The request failed with HTTP ${response.status}.`)
  }
  if (response.status === 204) return undefined as T
  return response.json() as Promise<T>
}
export const query = (values:Record<string,string|number|boolean|undefined>) => new URLSearchParams(Object.entries(values).filter(([,v])=>v!==undefined).map(([k,v])=>[k,String(v)])).toString()
export const formatDate = (value?:string|null) => value ? new Intl.DateTimeFormat('en',{month:'short',day:'numeric',year:'numeric'}).format(new Date(value)) : 'Not provided'
export const categories = ['FOOD','BOOKS','STATIONERY','FURNITURE','ELECTRONICS','OTHER']
