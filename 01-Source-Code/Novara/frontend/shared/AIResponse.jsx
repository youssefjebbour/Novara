import React from 'react';
import ReactMarkdown from 'react-markdown';
import remarkGfm from 'remark-gfm';
import './ai-response.css';

const components = {
  img: ({ alt }) => <span>{alt}</span>,
  table: ({ children }) => (
    <div className="ai-table-scroll" role="region" aria-label="Response table" tabIndex={0}>
      <table>{children}</table>
    </div>
  ),
};

export default function AIResponse({ children }) {
  return <ReactMarkdown skipHtml remarkPlugins={[remarkGfm]} components={components}>{children}</ReactMarkdown>;
}
