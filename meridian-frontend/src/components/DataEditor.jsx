import React from 'react'
import ConfidenceBar from './ConfidenceBar'
import CopyButton from './CopyButton'

const sampleFields = [
  { key: 'documentType', label: 'Document Type', value: 'Bill of Lading', confidence: 0.97 },
  { key: 'carrierName', label: 'Carrier Name', value: 'MAERSK LINE A/S', confidence: 0.94 },
  { key: 'bolNumber', label: 'B/L Number', value: 'MAEU-987654321', confidence: 0.99 },
  { key: 'shipper', label: 'Shipper', value: 'Global Logistics Corp.', confidence: 0.88 },
  { key: 'consignee', label: 'Consignee', value: 'Pacific Trade Ltd.', confidence: 0.91 },
  { key: 'portOfLoading', label: 'Port of Loading', value: 'Shanghai, CN', confidence: 0.95 },
  { key: 'portOfDischarge', label: 'Port of Discharge', value: 'Los Angeles, US', confidence: 0.93 },
  { key: 'totalWeightKg', label: 'Total Weight (KG)', value: '24,500', confidence: 0.76 },
  { key: 'containerId', label: 'Container ID', value: 'MSCU-7890123', confidence: 0.98 },
  { key: 'vesselName', label: 'Vessel Name', value: 'EVER GOLDEN', confidence: 0.92 },
]

// Keys to skip when rendering extracted data (internal/meta fields)
const SKIP_KEYS = new Set(['confidence', 'lineItems'])

const LABEL_MAP = {
  documentType: 'Document Type',
  carrierName: 'Carrier Name',
  bolNumber: 'B/L Number',
  totalWeightKg: 'Total Weight (KG)',
}

function buildFieldsFromData(data) {
  if (!data) return null
  const overallConfidence = data.confidence != null ? data.confidence : 0.5

  const fields = Object.entries(data)
    .filter(([key]) => !SKIP_KEYS.has(key))
    .map(([key, value]) => ({
      key,
      label: LABEL_MAP[key] || key.replace(/([A-Z])/g, ' $1').replace(/^./, s => s.toUpperCase()),
      value: value != null ? String(value) : '—',
      confidence: overallConfidence
    }))

  // Add line items as separate entries if present
  if (data.lineItems && Array.isArray(data.lineItems) && data.lineItems.length > 0) {
    data.lineItems.forEach((item, idx) => {
      const desc = item.description || `Item ${idx + 1}`
      const parts = []
      if (item.quantity != null) parts.push(`Qty: ${item.quantity}`)
      if (item.weightKg != null) parts.push(`${item.weightKg} kg`)
      if (item.value != null) parts.push(`Value: ${item.value}`)
      fields.push({
        key: `lineItem_${idx}`,
        label: `Line Item ${idx + 1}`,
        value: `${desc}${parts.length ? ' (' + parts.join(', ') + ')' : ''}`,
        confidence: overallConfidence
      })
    })
  }

  return fields
}

export default function DataEditor({ extractedData, isProcessing, processingError }) {
  const fields = extractedData ? buildFieldsFromData(extractedData) : null
  const displayFields = fields || sampleFields
  const overallConfidence = extractedData?.confidence

  return (
    <div className="h-full flex flex-col">
      {/* Header */}
      <div className="h-12 border-b border-white/10 flex items-center justify-between px-4 bg-navy-800/50">
        <h3 className="text-sm font-semibold text-white">Extracted Data</h3>
        <div className="flex items-center gap-2">
          <CopyButton data={extractedData || sampleFields} />
          <button className="px-3 py-1 text-xs bg-white/5 hover:bg-white/10 rounded-md text-slate-medium hover:text-white transition-colors">
            Export JSON
          </button>
        </div>
      </div>

      {/* Fields */}
      <div className="flex-1 overflow-y-auto p-4 space-y-3">
        {/* Error State */}
        {processingError && !isProcessing && (
          <div className="glass-card p-6 border border-red-500/30 slide-in">
            <div className="flex items-start gap-3">
              <div className="flex-shrink-0 w-10 h-10 rounded-full bg-red-500/20 flex items-center justify-center">
                <svg className="w-5 h-5 text-red-400" fill="none" stroke="currentColor" viewBox="0 0 24 24">
                  <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M12 9v2m0 4h.01m-6.938 4h13.856c1.54 0 2.502-1.667 1.732-2.5L13.732 4c-.77-.833-1.964-.833-2.732 0L4.082 16.5c-.77.833.192 2.5 1.732 2.5z" />
                </svg>
              </div>
              <div className="flex-1 min-w-0">
                <h4 className="text-sm font-semibold text-red-400 mb-1">Processing Failed</h4>
                <p className="text-xs text-red-300/80 break-words leading-relaxed">{processingError}</p>
                <p className="text-xs text-slate-medium mt-3">
                  Please check that the backend is running and API keys (LLAMA_CLOUD_API_KEY, GEMINI_API_KEY) are configured.
                </p>
              </div>
            </div>
          </div>
        )}

        {/* Loading State */}
        {isProcessing ? (
          <div className="space-y-3">
            {[...Array(8)].map((_, i) => (
              <div key={i} className="glass-card p-4 animate-pulse">
                <div className="h-3 bg-white/10 rounded w-1/3 mb-3"></div>
                <div className="h-4 bg-white/10 rounded w-2/3"></div>
              </div>
            ))}
          </div>
        ) : !processingError ? (
          /* Data Fields */
          displayFields.map((field, index) => (
            <div key={index} className="glass-card p-4 slide-in" style={{ animationDelay: `${index * 50}ms` }}>
              <div className="flex items-center justify-between mb-2">
                <label className="text-xs font-medium text-slate-medium uppercase tracking-wider">
                  {field.label}
                </label>
                <ConfidenceBar value={field.confidence} />
              </div>
              <input
                type="text"
                defaultValue={field.value}
                className={`w-full bg-transparent text-sm font-medium outline-none border-b pb-1 transition-colors ${
                  field.confidence < 0.7
                    ? 'border-red-500/50 text-red-300 focus:border-red-500'
                    : field.confidence < 0.9
                    ? 'border-yellow-500/50 text-yellow-100 focus:border-yellow-500'
                    : 'border-white/10 text-white focus:border-action-blue'
                }`}
              />
            </div>
          ))
        ) : null}
      </div>

      {/* Footer */}
      <div className="p-4 border-t border-white/10 bg-navy-800/50">
        <div className="flex items-center justify-between text-xs text-slate-medium mb-2">
          <span>Overall Confidence</span>
          <span className={`font-semibold ${
            processingError ? 'text-red-400' :
            overallConfidence != null ? 'text-emerald-success' : 'text-slate-medium'
          }`}>
            {processingError ? 'Error' :
             overallConfidence != null ? `${Math.round(overallConfidence * 100)}%` : '—'}
          </span>
        </div>
        <div className="w-full h-2 bg-white/10 rounded-full overflow-hidden">
          <div
            className={`h-full rounded-full transition-all duration-500 ${
              processingError
                ? 'bg-red-500'
                : 'bg-gradient-to-r from-yellow-500 via-action-blue to-emerald-success'
            }`}
            style={{
              width: processingError ? '100%' :
                     overallConfidence != null ? `${Math.round(overallConfidence * 100)}%` : '0%'
            }}
          ></div>
        </div>
      </div>
    </div>
  )
}