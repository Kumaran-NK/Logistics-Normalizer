import React from 'react'

export default function Breadcrumbs({ path }) {
  return (
    <nav className="flex items-center gap-2 text-sm">
      {path.map((item, index) => (
        <React.Fragment key={index}>
          {index > 0 && (
            <svg className="w-4 h-4 text-slate-medium" fill="none" stroke="currentColor" viewBox="0 0 24 24">
              <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M9 5l7 7-7 7" />
            </svg>
          )}
          <span className={index === path.length - 1 ? 'text-white font-medium' : 'text-slate-medium'}>
            {item}
          </span>
        </React.Fragment>
      ))}
    </nav>
  )
}