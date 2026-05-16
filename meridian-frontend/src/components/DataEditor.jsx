import React, { useEffect, useRef, useState, useMemo } from 'react'

import CopyButton from './CopyButton'
import { Download, Trash2, CheckCircle2, AlertCircle, Save, Loader2, ShieldCheck } from 'lucide-react'

const sampleFields = [
  { key: 'documentType', label: 'Document Type', value: 'Bill of Lading', confidence: 0.97 },
  { key: 'carrierName', label: 'Carrier Name', value: 'MAERSK LINE A/S', confidence: 0.94 },
  { key: 'bolNumber', label: 'B/L Number', value: 'MAEU-987654321', confidence: 0.99 },
  { key: 'shipperName', label: 'Shipper', value: 'Global Logistics Corp.', confidence: 0.88 },
  { key: 'consigneeName', label: 'Consignee', value: 'Pacific Trade Ltd.', confidence: 0.91 },
  { key: 'portOfLoading', label: 'Port of Loading', value: 'Shanghai, CN', confidence: 0.95 },
  { key: 'portOfDischarge', label: 'Port of Discharge', value: 'Los Angeles, US', confidence: 0.93 },
  { key: 'totalWeightKg', label: 'Total Weight (KG)', value: '24,500', confidence: 0.65 },
  { key: 'containerId', label: 'Container ID', value: 'MSCU-7890123', confidence: 0.98 },
  { key: 'vesselName', label: 'Vessel Name', value: 'EVER GOLDEN', confidence: 0.92 },
]

// Keys to hide from the editable fields list
const SKIP_KEYS = new Set(['confidence', 'lineItems', 'documentId'])
const LABEL_MAP = {
  documentType: 'Document Type',
  carrierName: 'Carrier Name',
  bolNumber: 'B/L Number',
  shipperName: 'Shipper',
  consigneeName: 'Consignee',
  portOfLoading: 'Port of Loading',
  portOfDischarge: 'Port of Discharge',
  vesselName: 'Vessel Name',
  containerId: 'Container ID',
  totalWeightKg: 'Total Weight (KG)',
}

function buildFieldsFromData(data) {
  if (!data) return null
  const overallConfidence = data.confidence != null ? data.confidence : 0.5

  const fields = Object.entries(data)
    .filter(([key]) => !SKIP_KEYS.has(key))
    .map(([key, fieldData]) => {
      const isComplex = fieldData && typeof fieldData === 'object' && 'value' in fieldData;
      const value = isComplex ? fieldData.value : fieldData;
      const confidence = isComplex ? fieldData.confidence : overallConfidence;
      const bbox = isComplex ? fieldData.bbox : null;

      return {
        key,
        label: LABEL_MAP[key] || key.replace(/([A-Z])/g, ' $1').replace(/^./, s => s.toUpperCase()),
        value: value != null ? String(value) : '—',
        confidence: confidence != null ? confidence : overallConfidence,
        bbox: bbox
      }
    })

  if (data.lineItems && Array.isArray(data.lineItems) && data.lineItems.length > 0) {
    data.lineItems.forEach((item, idx) => {
      const getVal = (field) => field && typeof field === 'object' && 'value' in field ? field.value : field;
      const getBbox = (field) => field && typeof field === 'object' && 'bbox' in field ? field.bbox : null;
      
      const desc = getVal(item.description) || `Item ${idx + 1}`
      const parts = []
      if (item.quantity != null && getVal(item.quantity) != null) parts.push(`Qty: ${getVal(item.quantity)}`)
      if (item.weightKg != null && getVal(item.weightKg) != null) parts.push(`${getVal(item.weightKg)} kg`)
      if (item.value != null && getVal(item.value) != null) parts.push(`Value: ${getVal(item.value)}`)
      
      fields.push({
        key: `lineItem_${idx}`,
        label: `Line Item ${idx + 1}`,
        value: `${desc}${parts.length ? ' (' + parts.join(', ') + ')' : ''}`,
        confidence: getVal(item.description) !== null ? (item.description?.confidence || overallConfidence) : overallConfidence,
        bbox: getBbox(item.description)
      })
    })
  }

  return fields
}

export default function DataEditor({ extractedData, isProcessing, processingError, documentId, setActiveBbox }) {
  // Memoize fields so they don't get rebuilt on every state change
  const displayFields = useMemo(() => {
    const fields = extractedData ? buildFieldsFromData(extractedData) : null
    return fields || sampleFields
  }, [extractedData])

  const overallConfidence = extractedData?.confidence
  const inputRefs = useRef({});
  const [editedValues, setEditedValues] = useState({});
  const [saveStatus, setSaveStatus] = useState('idle'); // 'idle', 'saving', 'saved', 'error'
  const [hasAnimated, setHasAnimated] = useState(false);
  const hasEdits = Object.keys(editedValues).length > 0;

  // Reset edit state when new document is loaded
  useEffect(() => {
    setEditedValues({});
    setSaveStatus('idle');
    setHasAnimated(false);
    // Allow animation to play once, then disable it
    const timer = setTimeout(() => setHasAnimated(true), 1500);
    return () => clearTimeout(timer);
  }, [extractedData]);

  // Auto-focus logic
  useEffect(() => {
    if (!isProcessing && displayFields) {
      const firstLowConfidence = displayFields.find(f => f.confidence < 0.70);
      if (firstLowConfidence && inputRefs.current[firstLowConfidence.key]) {
        inputRefs.current[firstLowConfidence.key].focus();
      }
    }
  }, [isProcessing, displayFields]);

  const handleFieldChange = (key, newValue) => {
    setEditedValues(prev => ({ ...prev, [key]: newValue }));
    setSaveStatus('idle');
  };

  const handleKeyDown = (e, field, index) => {
    if (e.key === 'Enter') {
      e.preventDefault();
      // On Enter, if confidence was low, consider it verified (turn color via editing state or just jump)
      // Auto-jump to next unverified field
      const unverifiedThreshold = 0.85;
      const nextUnverifiedIndex = displayFields.findIndex((f, idx) => idx > index && f.confidence < unverifiedThreshold && !editedValues.hasOwnProperty(f.key));
      
      let targetIndex = nextUnverifiedIndex;
      if (targetIndex === -1) {
        // Wrap around
        targetIndex = displayFields.findIndex(f => f.confidence < unverifiedThreshold && !editedValues.hasOwnProperty(f.key));
      }
      
      if (targetIndex !== -1 && targetIndex !== index) {
        const nextField = displayFields[targetIndex];
        if (inputRefs.current[nextField.key]) {
           inputRefs.current[nextField.key].focus();
        }
      }
    }
  };

  const handleFocus = (field) => {
    if (setActiveBbox && field.bbox) {
      // Clear first, then set with a fresh object copy so React always
      // detects a state change and re-fires the scroll-into-view effect,
      // even when the same field is focused twice in a row.
      setActiveBbox(null);
      requestAnimationFrame(() => {
        setActiveBbox({ ...field.bbox });
      });
    } else if (setActiveBbox) {
      setActiveBbox(null);
    }
  };

  const handleSave = async () => {
    if (!documentId || !hasEdits) return;

    setSaveStatus('saving');
    try {
      const response = await fetch(`/api/v1/documents/${documentId}`, {
        method: 'PUT',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          correctedFields: editedValues,
          status: 'VERIFIED'
        })
      });

      if (!response.ok) {
        throw new Error(`Server error: ${response.status}`);
      }

      setSaveStatus('saved');
      setEditedValues({});
      setTimeout(() => setSaveStatus('idle'), 3000);
    } catch (error) {
      console.error('Save failed:', error);
      setSaveStatus('error');
      setTimeout(() => setSaveStatus('idle'), 4000);
    }
  };

  const handleExportJson = () => {
    const data = extractedData || {};
    const merged = { ...data, ...editedValues };
    const blob = new Blob([JSON.stringify(merged, null, 2)], { type: 'application/json' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = 'extracted-data.json';
    a.click();
    URL.revokeObjectURL(url);
  };

  const downloadExcel = async (data) => {
    // Create a simple HTML table that Excel/WPS can open
    let html = `<html xmlns:o="urn:schemas-microsoft-com:office:office" 
                      xmlns:x="urn:schemas-microsoft-com:office:excel">
        <head><meta charset="UTF-8"></head>
        <body>
        <table border="1">
            <tr style="background-color:#0F172A;color:white;font-weight:bold;">
                <td>Field</td><td>Value</td><td>Confidence</td>
            </tr>`;
    
    if (data) {
        const getVal = (field) => field && typeof field === 'object' && 'value' in field ? field.value : (field || '');
        html += `<tr><td>Document Type</td><td>${getVal(data.documentType)}</td><td>${Math.round((data.confidence || 0) * 100)}%</td></tr>`;
        html += `<tr><td>Carrier Name</td><td>${getVal(data.carrierName)}</td><td></td></tr>`;
        html += `<tr><td>B/L Number</td><td>${getVal(data.bolNumber)}</td><td></td></tr>`;
        html += `<tr><td>Total Weight (KG)</td><td>${getVal(data.totalWeightKg)}</td><td></td></tr>`;
    }
    
    html += `</table></body></html>`;
    
    // Download as .xls (WPS opens this natively)
    const blob = new Blob([html], { type: 'application/vnd.ms-excel' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = `meridian_${new Date().toISOString().slice(0,10)}.xls`;
    a.click();
  };

  return (
    <div className="h-full flex flex-col bg-slate-900 text-slate-300 font-mono text-sm border-l border-slate-700">
      {/* Header */}
      <div className="h-12 border-b border-slate-700 flex items-center justify-between px-4 bg-slate-950 flex-shrink-0">
        <h3 className="font-semibold text-slate-100 flex items-center gap-2">
          <span className="text-blue-500">{'{ }'}</span> data.json
          {saveStatus === 'saved' && (
            <span className="flex items-center gap-1 text-xs text-emerald-400 font-normal ml-2 animate-pulse">
              <ShieldCheck className="w-3.5 h-3.5" /> Verified
            </span>
          )}
        </h3>
        <div className="flex items-center gap-2">
          {/* Export Excel Button */}
          {extractedData && (
            <button
              onClick={() => downloadExcel({ ...extractedData, ...editedValues })}
              className="flex items-center gap-1.5 px-3 py-1.5 rounded text-xs font-semibold transition-all bg-emerald-600 hover:bg-emerald-500 text-white shadow-lg shadow-emerald-500/20"
              title="Download Excel"
            >
              <Download className="w-3.5 h-3.5" /> Download Excel
            </button>
          )}

          {/* Save Button */}
          {extractedData && (
            <button
              onClick={handleSave}
              disabled={!hasEdits || saveStatus === 'saving'}
              className={`flex items-center gap-1.5 px-3 py-1.5 rounded text-xs font-semibold transition-all ${
                saveStatus === 'saving'
                  ? 'bg-blue-600/50 text-blue-300 cursor-wait'
                  : saveStatus === 'saved'
                  ? 'bg-emerald-600 text-white'
                  : saveStatus === 'error'
                  ? 'bg-red-600 text-white'
                  : hasEdits
                  ? 'bg-blue-600 hover:bg-blue-500 text-white shadow-lg shadow-blue-500/20'
                  : 'bg-slate-800 text-slate-500 cursor-not-allowed'
              }`}
              title={hasEdits ? 'Save corrections and mark as verified' : 'No changes to save'}
            >
              {saveStatus === 'saving' ? (
                <><Loader2 className="w-3.5 h-3.5 animate-spin" /> Saving...</>
              ) : saveStatus === 'saved' ? (
                <><CheckCircle2 className="w-3.5 h-3.5" /> Saved!</>
              ) : saveStatus === 'error' ? (
                <><AlertCircle className="w-3.5 h-3.5" /> Error</>
              ) : (
                <><Save className="w-3.5 h-3.5" /> Save Changes</>
              )}
            </button>
          )}
          <CopyButton data={extractedData || sampleFields} />
          <button onClick={handleExportJson} className="p-1.5 text-slate-400 hover:text-slate-100 hover:bg-slate-800 rounded transition-colors" title="Export JSON">
            <Download className="w-4 h-4" />
          </button>
          <button className="p-1.5 text-slate-400 hover:text-slate-100 hover:bg-slate-800 rounded transition-colors" title="Clear">
            <Trash2 className="w-4 h-4" />
          </button>
        </div>
      </div>

      {/* Fields */}
      <div className="flex-1 overflow-y-auto p-4 space-y-4">
        {/* Error State */}
        {processingError && !isProcessing && (
          <div className="p-4 border border-red-500/30 bg-red-950/30 rounded">
            <div className="flex items-start gap-3">
              <AlertCircle className="w-5 h-5 text-red-400 flex-shrink-0 mt-0.5" />
              <div className="flex-1 min-w-0">
                <h4 className="text-sm font-semibold text-red-400 mb-1">Processing Failed</h4>
                <p className="text-xs text-red-300/80 break-words leading-relaxed">{processingError}</p>
              </div>
            </div>
          </div>
        )}

        {/* Loading State */}
        {isProcessing ? (
          <div className="space-y-3">
            {[...Array(8)].map((_, i) => (
              <div key={i} className="p-3 bg-slate-800/50 rounded animate-pulse border border-slate-700/50">
                <div className="h-3 bg-slate-700 rounded w-1/3 mb-3"></div>
                <div className="h-4 bg-slate-700 rounded w-2/3"></div>
              </div>
            ))}
          </div>
        ) : !processingError ? (
          /* Data Fields — key={field.key} prevents React from re-mounting on state change */
          displayFields.map((field, index) => {
            const isHighConfidence = field.confidence >= 0.90;
            const isMediumConfidence = field.confidence >= 0.70 && field.confidence < 0.90;
            const isLowConfidence = field.confidence < 0.70;

            let borderClass = 'border-slate-700 focus:border-blue-500';
            if (isMediumConfidence) borderClass = 'border-amber-500/50 focus:border-amber-500';
            if (isLowConfidence) borderClass = 'border-red-500 focus:border-red-500';

            const isEdited = editedValues.hasOwnProperty(field.key);

            return (
              <div
                key={field.key}
                className={`flex flex-col bg-slate-950/50 p-3 rounded border transition-colors ${
                  isEdited ? 'border-blue-500/50 bg-blue-950/20' : 'border-slate-800 hover:border-slate-600'
                } ${!hasAnimated ? 'slide-in' : ''}`}
                style={!hasAnimated ? { animationDelay: `${index * 50}ms` } : undefined}
              >
                <div className="flex items-center justify-between mb-2">
                  <label className="text-xs text-slate-500 select-none">
                    <span className="text-pink-500 mr-1">"</span>
                    <span className="text-blue-300">{field.key}</span>
                    <span className="text-pink-500 ml-1">"</span>
                    <span className="text-slate-500 ml-1">:</span>
                  </label>
                  <div className="flex items-center gap-2">
                    {isEdited && (
                      <span className="text-xs text-blue-400 font-semibold">edited</span>
                    )}
                    {isHighConfidence && <CheckCircle2 className="w-4 h-4 text-emerald-500" />}
                    {isMediumConfidence && (
                      <div className="group relative flex items-center">
                        <AlertCircle className="w-4 h-4 text-amber-500 cursor-help" />
                        <span className="absolute -top-8 right-0 scale-0 transition-all rounded bg-amber-900 p-1 text-xs text-amber-100 group-hover:scale-100 z-10 whitespace-nowrap">
                          Verify
                        </span>
                      </div>
                    )}
                    {isLowConfidence && <AlertCircle className="w-4 h-4 text-red-500" />}
                    <span className="text-xs text-slate-600">{Math.round(field.confidence * 100)}%</span>
                  </div>
                </div>
                <div className="flex items-center">
                  <span className="text-green-500 mr-2">"</span>
                  <input
                    ref={el => inputRefs.current[field.key] = el}
                    type="text"
                    defaultValue={field.value}
                    onChange={(e) => handleFieldChange(field.key, e.target.value)}
                    onKeyDown={(e) => handleKeyDown(e, field, index)}
                    onFocus={() => handleFocus(field)}
                    className={`flex-1 bg-transparent text-green-300 outline-none border-b pb-1 transition-colors ${borderClass}`}
                  />
                  <span className="text-green-500 ml-2">",</span>
                </div>
              </div>
            )
          })
        ) : null}
      </div>

      {/* Footer */}
      <div className="h-10 px-4 border-t border-slate-700 bg-slate-950 flex items-center justify-between text-xs text-slate-500 flex-shrink-0">
        <div className="flex items-center gap-4">
          <span>UTF-8</span>
          <span>JSON</span>
          {hasEdits && <span className="text-blue-400">{Object.keys(editedValues).length} field(s) modified</span>}
        </div>
        <div className="flex items-center gap-2">
          <span>Confidence</span>
          <span className={`font-semibold ${
            processingError ? 'text-red-400' :
            overallConfidence != null ? 'text-emerald-500' : 'text-slate-400'
          }`}>
            {processingError ? 'Error' :
             overallConfidence != null ? `${Math.round(overallConfidence * 100)}%` : '—'}
          </span>
        </div>
      </div>
    </div>
  )
}