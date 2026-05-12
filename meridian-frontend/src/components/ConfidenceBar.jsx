import React from 'react'

export default function ConfidenceBar({ value }) {
  const percentage = Math.round(value * 100)

  const getColor = (val) => {
    if (val >= 0.9) return 'text-emerald-success bg-emerald-success'
    if (val >= 0.7) return 'text-yellow-400 bg-yellow-400'
    return 'text-red-400 bg-red-400'
  }

  const getBgColor = (val) => {
    if (val >= 0.9) return 'bg-emerald-success'
    if (val >= 0.7) return 'bg-yellow-400'
    return 'bg-red-400'
  }

  return (
    <div className="flex items-center gap-2">
      <div className="w-16 h-1.5 bg-white/10 rounded-full overflow-hidden">
        <div
          className={`h-full ${getBgColor(value)} rounded-full transition-all duration-300`}
          style={{ width: `${percentage}%` }}
        ></div>
      </div>
      <span className={`text-xs font-mono font-semibold ${getColor(value).split(' ')[0]}`}>
        {percentage}%
      </span>
    </div>
  )
}