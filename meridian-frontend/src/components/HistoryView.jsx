import React, { useState, useEffect } from 'react'
import { FileText, Database, Code, CheckCircle, XCircle, Clock, ShieldCheck, AlertCircle, Search, Filter } from 'lucide-react'

/**
 * Renders basic markdown text into styled HTML elements.
 * Handles headers, bold, tables, horizontal rules, and paragraphs.
 */
function SimpleMarkdown({ text }) {
  if (!text) return <span className="text-slate-400 italic">No content available.</span>

  const lines = text.split('\n')
  const elements = []
  let i = 0

  while (i < lines.length) {
    const line = lines[i]

    // Horizontal rule
    if (/^---+$/.test(line.trim())) {
      elements.push(<hr key={i} className="border-slate-300 my-3" />)
      i++
      continue
    }

    // Headers
    if (line.startsWith('# ')) {
      elements.push(<h1 key={i} className="text-lg font-bold text-slate-800 mt-4 mb-2">{line.slice(2)}</h1>)
      i++; continue
    }
    if (line.startsWith('## ')) {
      elements.push(<h2 key={i} className="text-base font-bold text-slate-700 mt-3 mb-1.5">{line.slice(3)}</h2>)
      i++; continue
    }
    if (line.startsWith('### ')) {
      elements.push(<h3 key={i} className="text-sm font-bold text-slate-700 mt-2 mb-1">{line.slice(4)}</h3>)
      i++; continue
    }

    // Table detection: look for | in current and next line with |---|
    if (line.includes('|') && i + 1 < lines.length && /^\|?[\s-|]+\|?$/.test(lines[i + 1]?.trim())) {
      const tableRows = []
      let j = i
      while (j < lines.length && lines[j].includes('|')) {
        const cells = lines[j].split('|').map(c => c.trim()).filter(c => c.length > 0)
        if (!/^[\s-]+$/.test(cells.join(''))) {
          tableRows.push(cells)
        }
        j++
      }
      if (tableRows.length > 0) {
        const header = tableRows[0]
        const body = tableRows.slice(1)
        elements.push(
          <div key={i} className="overflow-x-auto my-3">
            <table className="w-full text-xs border-collapse">
              <thead>
                <tr className="bg-slate-100">
                  {header.map((h, ci) => (
                    <th key={ci} className="border border-slate-300 px-3 py-1.5 text-left font-semibold text-slate-700">{h}</th>
                  ))}
                </tr>
              </thead>
              <tbody>
                {body.map((row, ri) => (
                  <tr key={ri} className={ri % 2 === 0 ? 'bg-white' : 'bg-slate-50'}>
                    {row.map((cell, ci) => (
                      <td key={ci} className="border border-slate-300 px-3 py-1.5 text-slate-600">{cell}</td>
                    ))}
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )
        i = j
        continue
      }
    }

    // Empty lines
    if (line.trim() === '') {
      i++
      continue
    }

    // Regular paragraph with inline bold
    const renderInline = (text) => {
      const parts = text.split(/(\*\*.*?\*\*)/g)
      return parts.map((part, pi) => {
        if (part.startsWith('**') && part.endsWith('**')) {
          return <strong key={pi} className="font-semibold text-slate-800">{part.slice(2, -2)}</strong>
        }
        return <span key={pi}>{part}</span>
      })
    }

    elements.push(
      <p key={i} className="text-sm text-slate-600 leading-relaxed my-1">
        {renderInline(line)}
      </p>
    )
    i++
  }

  return <div>{elements}</div>
}

/**
 * Renders a JSON string with syntax highlighting.
 */
function JsonHighlight({ jsonString }) {
  if (!jsonString) return <span className="text-slate-400 italic">No JSON available.</span>

  let formatted
  try {
    formatted = JSON.stringify(JSON.parse(jsonString), null, 2)
  } catch (e) {
    // If it's not valid JSON, show it raw
    return <pre className="text-sm font-mono text-slate-600 whitespace-pre-wrap break-words">{jsonString}</pre>
  }

  // Syntax-highlight the JSON
  const highlighted = formatted.replace(
    /("(\\u[a-zA-Z0-9]{4}|\\[^u]|[^\\"])*"(\s*:)?|\b(true|false|null)\b|-?\d+(?:\.\d*)?(?:[eE][+-]?\d+)?)/g,
    (match) => {
      let cls = 'text-emerald-600' // number
      if (/^"/.test(match)) {
        if (/:$/.test(match)) {
          cls = 'text-blue-600 font-semibold' // key
          match = match.slice(0, -1) + ':' // keep the colon outside the span
          return `<span class="${cls}">${match.slice(0, -1)}</span>:`
        } else {
          cls = 'text-amber-700' // string value
        }
      } else if (/true|false/.test(match)) {
        cls = 'text-purple-600' // boolean
      } else if (/null/.test(match)) {
        cls = 'text-slate-400 italic' // null
      }
      return `<span class="${cls}">${match}</span>`
    }
  )

  return (
    <pre
      className="text-sm font-mono leading-relaxed whitespace-pre-wrap break-words"
      dangerouslySetInnerHTML={{ __html: highlighted }}
    />
  )
}

export default function HistoryView() {
  const [history, setHistory] = useState([])
  const [loading, setLoading] = useState(true)
  const [selectedDoc, setSelectedDoc] = useState(null)
  const [page, setPage] = useState(0)
  const [totalPages, setTotalPages] = useState(1)
  const [totalElements, setTotalElements] = useState(0)
  const [loadingMore, setLoadingMore] = useState(false)
  const [searchQuery, setSearchQuery] = useState('')
  const [filterStatus, setFilterStatus] = useState('ALL')

  // Effect for debouncing search and status filter
  useEffect(() => {
    const handler = setTimeout(() => {
      setPage(0)
      fetchHistory(0, searchQuery, filterStatus)
    }, 400) // 400ms debounce

    return () => clearTimeout(handler)
  }, [searchQuery, filterStatus])

  useEffect(() => {
    // Establish SSE Connection for real-time updates
    const eventSource = new EventSource('/api/v1/documents/stream')

    eventSource.addEventListener('documentUpdate', (event) => {
      try {
        const updatedDoc = JSON.parse(event.data)
        setHistory(prevHistory => {
          const exists = prevHistory.some(doc => doc.id === updatedDoc.id)
          if (exists) {
            // Update existing document
            const newHistory = prevHistory.map(doc => 
              doc.id === updatedDoc.id ? updatedDoc : doc
            )
            return newHistory.sort((a, b) => new Date(b.createdAt) - new Date(a.createdAt))
          } else {
            // Add new document to top (if it matches filter, we loosely assume it does for real-time UX)
            return [updatedDoc, ...prevHistory].sort((a, b) => new Date(b.createdAt) - new Date(a.createdAt))
          }
        })
        
        // Also update selectedDoc if it's currently selected
        setSelectedDoc(prev => (prev && prev.id === updatedDoc.id) ? updatedDoc : prev)
      } catch (error) {
        console.error("Failed to parse SSE event data", error)
      }
    })

    eventSource.onerror = (error) => {
      console.error('SSE Error:', error)
      eventSource.close()
    }

    return () => {
      eventSource.close()
    }
  }, [])

  const fetchHistory = async (pageNumber = 0, query = searchQuery, status = filterStatus) => {
    try {
      if (pageNumber > 0) setLoadingMore(true)
      else setLoading(true)

      let url = `/api/v1/documents/history?page=${pageNumber}&size=20`
      if (query && query.trim() !== '') {
        url += `&query=${encodeURIComponent(query.trim())}`
      }
      if (status !== 'ALL') {
        url += `&status=${encodeURIComponent(status)}`
      }

      const response = await fetch(url)
      const data = await response.json()
      
      setTotalPages(data.totalPages)
      setTotalElements(data.totalElements)
      
      if (pageNumber === 0) {
        setHistory(data.content)
      } else {
        setHistory(prev => [...prev, ...data.content])
      }
    } catch (error) {
      console.error('Failed to fetch history:', error)
    } finally {
      setLoading(false)
      setLoadingMore(false)
    }
  }

  const handleLoadMore = () => {
    if (page < totalPages - 1) {
      const nextPage = page + 1
      setPage(nextPage)
      fetchHistory(nextPage)
    }
  }

  const getStatusIcon = (status) => {
    switch (status) {
      case 'COMPLETED': return <CheckCircle className="w-4 h-4" />
      case 'VERIFIED': return <ShieldCheck className="w-4 h-4" />
      case 'FAILED': return <XCircle className="w-4 h-4" />
      default: return <Clock className="w-4 h-4" />
    }
  }

  const getStatusColor = (status) => {
    switch (status) {
      case 'COMPLETED': return 'text-emerald-600'
      case 'VERIFIED': return 'text-blue-600'
      case 'FAILED': return 'text-red-600'
      default: return 'text-amber-600'
    }
  }

  if (loading) {
    return (
      <div className="h-full flex items-center justify-center bg-slate-50">
        <div className="flex items-center gap-3 text-slate-500">
          <div className="w-5 h-5 border-2 border-slate-300 border-t-blue-500 rounded-full animate-spin"></div>
          Loading history...
        </div>
      </div>
    )
  }

  return (
    <div className="h-full flex flex-col bg-slate-50">
      {/* Top Header */}
      <div className="bg-white px-6 py-4 border-b border-slate-200 flex-shrink-0 flex items-center justify-between">
        <div>
          <h2 className="text-xl font-bold text-slate-800">Processing History</h2>
          <p className="text-sm text-slate-500">View previous uploads and AI extraction results. {totalElements} document(s) found.</p>
        </div>
        <div className="flex items-center gap-3">
          <div className="relative">
            <Search className="w-4 h-4 text-slate-400 absolute left-3 top-1/2 -translate-y-1/2" />
            <input 
              type="text" 
              placeholder="Search tracking, carrier..." 
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
              className="pl-9 pr-4 py-2 text-sm border border-slate-200 rounded-md focus:outline-none focus:ring-2 focus:ring-blue-500 focus:border-transparent w-64 text-slate-700 bg-slate-50"
            />
          </div>
          <div className="relative">
            <Filter className="w-4 h-4 text-slate-400 absolute left-3 top-1/2 -translate-y-1/2 pointer-events-none" />
            <select
              value={filterStatus}
              onChange={(e) => setFilterStatus(e.target.value)}
              className="pl-9 pr-8 py-2 text-sm border border-slate-200 rounded-md focus:outline-none focus:ring-2 focus:ring-blue-500 focus:border-transparent appearance-none bg-slate-50 text-slate-700 cursor-pointer"
            >
              <option value="ALL">All Status</option>
              <option value="COMPLETED">Completed</option>
              <option value="VERIFIED">Verified</option>
              <option value="FAILED">Failed</option>
              <option value="PROCESSING">Processing</option>
            </select>
            {/* Custom dropdown arrow */}
            <div className="pointer-events-none absolute inset-y-0 right-0 flex items-center px-2 text-slate-500">
              <svg className="fill-current h-4 w-4" xmlns="http://www.w3.org/2000/svg" viewBox="0 0 20 20">
                <path d="M9.293 12.95l.707.707L15.657 8l-1.414-1.414L10 10.828 5.757 6.586 4.343 8z" />
              </svg>
            </div>
          </div>
        </div>
      </div>

      <div className="flex-1 flex overflow-hidden">
        {/* Left List */}
        <div className="w-1/3 border-r border-slate-200 overflow-y-auto bg-white">
          {history.length === 0 ? (
            <div className="p-6 text-center text-slate-500">
              <FileText className="w-10 h-10 mx-auto mb-3 text-slate-300" />
              <p>No previous documents found.</p>
              <p className="text-xs text-slate-400 mt-1">Upload a document to get started.</p>
            </div>
          ) : (
            <ul className="divide-y divide-slate-100">
              {history.map(doc => (
                <li
                  key={doc.id}
                  className={`p-4 cursor-pointer transition-colors ${selectedDoc?.id === doc.id ? 'bg-blue-50 border-l-4 border-blue-500' : 'hover:bg-slate-50 border-l-4 border-transparent'}`}
                  onClick={() => setSelectedDoc(doc)}
                >
                  <div className="flex items-center gap-3 mb-2">
                    <FileText className="w-5 h-5 text-slate-400 flex-shrink-0" />
                    <span className="font-medium text-slate-700 truncate text-sm">{doc.fileName}</span>
                  </div>
                  <div className="flex items-center justify-between text-sm">
                    <span className={`flex items-center gap-1 text-xs font-medium ${getStatusColor(doc.status)}`}>
                      {getStatusIcon(doc.status)}
                      {doc.status}
                    </span>
                    <span className="text-slate-400 text-xs">
                      {new Date(doc.createdAt).toLocaleString()}
                    </span>
                  </div>
                  {doc.confidence != null && (
                    <div className="mt-2">
                      <div className="flex items-center justify-between text-xs text-slate-500 mb-1">
                        <span>Confidence</span>
                        <span className="font-medium">{Math.round(doc.confidence * 100)}%</span>
                      </div>
                      <div className="w-full bg-slate-200 rounded-full h-1.5">
                        <div
                          className={`h-1.5 rounded-full transition-all ${doc.confidence >= 0.8 ? 'bg-emerald-500' : doc.confidence >= 0.5 ? 'bg-amber-500' : 'bg-red-500'}`}
                          style={{ width: `${Math.round(doc.confidence * 100)}%` }}
                        />
                      </div>
                    </div>
                  )}
                </li>
              ))}
            </ul>
          )}
          
          {/* Load More Button */}
          {page < totalPages - 1 && (
            <div className="p-4 text-center border-t border-slate-200">
              <button
                onClick={handleLoadMore}
                disabled={loadingMore}
                className="w-full py-2 bg-slate-100 hover:bg-slate-200 text-slate-700 text-sm font-medium rounded-md transition-colors disabled:opacity-50"
              >
                {loadingMore ? 'Loading...' : 'Load More Documents'}
              </button>
            </div>
          )}
        </div>

        {/* Right Details */}
        <div className="flex-1 bg-slate-50 flex flex-col overflow-hidden">
          {selectedDoc ? (
            <div className="flex-1 grid grid-cols-2 p-4 gap-4 overflow-hidden">
              {/* LlamaParse Panel */}
              <div className="bg-white rounded-lg border border-slate-200 flex flex-col overflow-hidden shadow-sm">
                <div className="bg-slate-100 px-4 py-2.5 border-b border-slate-200 flex items-center gap-2 flex-shrink-0">
                  <Database className="w-4 h-4 text-indigo-500" />
                  <h3 className="font-semibold text-slate-700 text-sm">LlamaParse Output</h3>
                  <span className="text-xs text-slate-400 ml-auto">Raw Markdown</span>
                </div>
                <div className="flex-1 p-4 overflow-y-auto">
                  <SimpleMarkdown text={selectedDoc.rawMarkdown} />
                </div>
              </div>

              {/* Gemini Panel */}
              <div className="bg-white rounded-lg border border-slate-200 flex flex-col overflow-hidden shadow-sm">
                <div className="bg-slate-100 px-4 py-2.5 border-b border-slate-200 flex items-center gap-2 flex-shrink-0">
                  <Code className="w-4 h-4 text-emerald-500" />
                  <h3 className="font-semibold text-slate-700 text-sm">Gemini Normalized</h3>
                  <span className="text-xs text-slate-400 ml-auto">Structured JSON</span>
                </div>
                <div className="flex-1 p-4 overflow-y-auto bg-slate-50/50">
                  {selectedDoc.errorMessage ? (
                    <div className="p-3 bg-red-50 border border-red-200 rounded text-sm text-red-700 flex items-start gap-2">
                      <AlertCircle className="w-4 h-4 mt-0.5 flex-shrink-0" />
                      <span>{selectedDoc.errorMessage}</span>
                    </div>
                  ) : (
                    <JsonHighlight jsonString={selectedDoc.normalizedJson} />
                  )}
                </div>
              </div>
            </div>
          ) : (
            <div className="flex-1 flex flex-col items-center justify-center text-slate-500">
              <FileText className="w-12 h-12 text-slate-300 mb-3" />
              <p className="font-medium">Select a document</p>
              <p className="text-sm text-slate-400">Click on a document from the list to view extraction details.</p>
            </div>
          )}
        </div>
      </div>
    </div>
  )
}
